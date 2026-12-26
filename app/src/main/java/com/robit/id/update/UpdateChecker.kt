package com.robit.id.update

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.widget.Toast
import androidx.core.app.NotificationCompat
import androidx.core.content.FileProvider
import com.robit.id.BuildConfig
import com.robit.id.CrashLog
import com.robit.id.MainActivity
import com.robit.id.R
import com.robit.id.data.ModulePrefs
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

data class UpdateInfo(
    val version: String,
    val url: String,
    val apkUrl: String,
    val notes: String,
)

enum class CheckResult { NEW, LATEST, FAILED }

sealed class UpdateDownloadState {
    data object Idle : UpdateDownloadState()
    data class Downloading(
        val version: String,
        val progress: Int, // 0..100, or -1 if unknown
        val downloadedBytes: Long,
        val totalBytes: Long,
    ) : UpdateDownloadState()
    data class Ready(val version: String, val file: File) : UpdateDownloadState()
    data class Error(val version: String, val message: String) : UpdateDownloadState()
}

object UpdateChecker {
    private const val API = "https://api.github.com/repos/nurzenzayn-bot/ROBIT/releases/latest"
    private const val FALLBACK_URL = "https://github.com/nurzenzayn-bot/ROBIT/releases/latest"
    private const val INTERVAL_MS = 6 * 60 * 60 * 1000L

    private const val CH_UPDATE = "robit_updates"
    private const val ID_NOTIF_AVAILABLE = 9971
    private const val ID_NOTIF_DOWNLOAD = 9972

    private val executor = Executors.newSingleThreadExecutor()
    private val dlExecutor = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())

    private val _downloadState = MutableStateFlow<UpdateDownloadState>(UpdateDownloadState.Idle)
    val downloadState: StateFlow<UpdateDownloadState> = _downloadState.asStateFlow()

    @Volatile
    private var running = false

    @Volatile
    private var downloading = false

    fun currentVersion(ctx: Context): String = try {
        ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName ?: BuildConfig.VERSION_NAME
    } catch (_: Throwable) {
        BuildConfig.VERSION_NAME
    }

    private fun parts(v: String): List<Int> =
        v.trim().removePrefix("v").removePrefix("V").split('.', '-', '+')
            .map { part -> part.takeWhile { it.isDigit() }.toIntOrNull() ?: 0 }

    fun isNewer(candidate: String, current: String): Boolean {
        if (candidate.isBlank() || current.isBlank()) return false
        val a = parts(candidate)
        val b = parts(current)
        for (i in 0 until maxOf(a.size, b.size)) {
            val x = a.getOrElse(i) { 0 }
            val y = b.getOrElse(i) { 0 }
            if (x != y) return x > y
        }
        return false
    }

    fun available(ctx: Context, p: ModulePrefs): UpdateInfo? {
        if (!p.updateCheck || p.updateVersion.isBlank()) return null
        if (!isNewer(p.updateVersion, currentVersion(ctx))) return null
        return UpdateInfo(
            version = p.updateVersion,
            url = p.updateUrl.ifBlank { FALLBACK_URL },
            apkUrl = p.updateApkUrl,
            notes = p.updateNotes,
        )
    }

    fun refresh(ctx: Context, p: ModulePrefs, force: Boolean = false, onDone: ((CheckResult) -> Unit)? = null) {
        val now = System.currentTimeMillis()
        if (!force && (!p.updateCheck || now - p.updateCheckedAt < INTERVAL_MS)) return
        if (running) {
            if (onDone != null) main.post { onDone(CheckResult.FAILED) }
            return
        }
        running = true
        val app = ctx.applicationContext
        executor.execute {
            val result = try {
                fetch(app, ModulePrefs(app))
            } catch (_: java.io.IOException) {
                CheckResult.FAILED
            } catch (e: Throwable) {
                CrashLog.append(app, "update.check", e)
                CheckResult.FAILED
            } finally {
                running = false
            }
            if (result == CheckResult.NEW) {
                val prefs = ModulePrefs(app)
                if (prefs.updateCheck) {
                    showAvailableNotification(app, prefs.updateVersion, prefs.updateNotes)
                }
            }
            if (onDone != null) main.post { onDone(result) }
        }
    }

    private fun pickApkAssetUrl(assets: JSONArray?): String {
        if (assets == null || assets.length() == 0) return ""
        val flavor = BuildConfig.FLAVOR.lowercase()
        var flavorRelease = ""
        var flavorAny = ""
        var anyRelease = ""
        var anyApk = ""
        for (i in 0 until assets.length()) {
            val o = assets.optJSONObject(i) ?: continue
            val name = o.optString("name").lowercase()
            val url = o.optString("browser_download_url")
            if (!name.endsWith(".apk") || url.isBlank()) continue
            val isFlavor = flavor.isNotBlank() && name.contains(flavor)
            val isRelease = name.contains("release")
            if (isFlavor && isRelease && flavorRelease.isBlank()) flavorRelease = url
            if (isFlavor && flavorAny.isBlank()) flavorAny = url
            if (isRelease && anyRelease.isBlank()) anyRelease = url
            if (anyApk.isBlank()) anyApk = url
        }
        return flavorRelease.ifBlank { flavorAny.ifBlank { anyRelease.ifBlank { anyApk } } }
    }

    private fun fetch(ctx: Context, p: ModulePrefs): CheckResult {
        val c = URL(API).openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 8000
            c.readTimeout = 8000
            c.setRequestProperty("Accept", "application/vnd.github+json")
            c.setRequestProperty("User-Agent", "ROBIT/" + currentVersion(ctx) + " github.com/nurzenzayn-bot/ROBIT")
            val code = c.responseCode
            if (code == 404) {
                p.updateCheckedAt = System.currentTimeMillis()
                return CheckResult.LATEST
            }
            if (code != 200) return CheckResult.FAILED
            val body = c.inputStream.bufferedReader().use { it.readText() }
            val json = JSONObject(body)
            val tag = json.optString("tag_name").trim().removePrefix("v").removePrefix("V")
            if (tag.isBlank()) return CheckResult.FAILED
            val apkUrl = pickApkAssetUrl(json.optJSONArray("assets"))
            p.updateVersion = tag
            p.updateUrl = json.optString("html_url").ifBlank { FALLBACK_URL }
            p.updateApkUrl = apkUrl
            p.updateNotes = json.optString("body").trim().take(600)
            p.updateCheckedAt = System.currentTimeMillis()
            return if (isNewer(tag, currentVersion(ctx))) CheckResult.NEW else CheckResult.LATEST
        } finally {
            c.disconnect()
        }
    }

    /**
     * Downloads the release APK directly inside the app (following GitHub redirects),
     * reports progress via StateFlow & notification, and launches the system installer.
     */
    fun startDownloadAndInstall(ctx: Context, info: UpdateInfo) {
        val app = ctx.applicationContext
        if (info.apkUrl.isBlank()) {
            _downloadState.value = UpdateDownloadState.Error(
                info.version,
                "File APK belum tersedia di rilis GitHub v${info.version}."
            )
            return
        }
        val existing = apkFile(app, info.version)
        if (existing.exists() && existing.length() > 100_000L) {
            if (verifyApkSignature(app, existing)) {
                _downloadState.value = UpdateDownloadState.Ready(info.version, existing)
                installApk(app, existing)
                return
            } else {
                existing.delete()
            }
        }
        if (downloading) return
        downloading = true
        _downloadState.value = UpdateDownloadState.Downloading(info.version, 0, 0L, -1L)
        showDownloadNotification(app, info.version, 0)

        dlExecutor.execute {
            val part = File(updatesDir(app), "robit-update-${safeVersion(info.version)}.apk.part")
            val dest = apkFile(app, info.version)
            var conn: HttpURLConnection? = null
            try {
                // Clean old cached APKs
                updatesDir(app).listFiles()?.forEach { f ->
                    if (f != part && f != dest) f.delete()
                }
                conn = openFollowingRedirects(info.apkUrl, currentVersion(app))
                val code = conn.responseCode
                if (code != 200) {
                    throw IllegalStateException("Server mengembalikan HTTP $code")
                }
                val total = conn.contentLengthLong
                var downloaded = 0L
                var lastPct = -1
                conn.inputStream.use { input ->
                    FileOutputStream(part).use { output ->
                        val buf = ByteArray(16 * 1024)
                        while (true) {
                            val read = input.read(buf)
                            if (read <= 0) break
                            output.write(buf, 0, read)
                            downloaded += read
                            val pct = if (total > 0L) ((downloaded * 100L) / total).toInt().coerceIn(0, 100) else -1
                            if (pct != lastPct) {
                                lastPct = pct
                                _downloadState.value = UpdateDownloadState.Downloading(info.version, pct, downloaded, total)
                                if (pct < 0 || pct % 5 == 0 || pct == 100) {
                                    showDownloadNotification(app, info.version, pct)
                                }
                            }
                        }
                        output.flush()
                    }
                }
                if (downloaded < 100_000L) {
                    throw IllegalStateException("File APK yang diunduh tidak valid.")
                }
                if (dest.exists()) dest.delete()
                if (!part.renameTo(dest)) {
                    part.copyTo(dest, overwrite = true)
                    part.delete()
                }
                if (!verifyApkSignature(app, dest)) {
                    dest.delete()
                    throw IllegalStateException("Tanda tangan APK tidak cocok atau file rusak.")
                }
                _downloadState.value = UpdateDownloadState.Ready(info.version, dest)
                showReadyNotification(app, info.version, dest)
                main.post { installApk(app, dest) }
            } catch (e: Throwable) {
                try { part.delete() } catch (_: Throwable) { }
                CrashLog.append(app, "update.download", e)
                val msg = e.message?.take(120) ?: "Gagal mengunduh pembaruan."
                _downloadState.value = UpdateDownloadState.Error(info.version, msg)
                cancelDownloadNotification(app)
            } finally {
                conn?.disconnect()
                downloading = false
            }
        }
    }

    fun installApk(ctx: Context, file: File) {
        val app = ctx.applicationContext
        if (!file.exists()) {
            Toast.makeText(app, "File APK tidak ditemukan. Silakan unduh ulang.", Toast.LENGTH_SHORT).show()
            return
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !app.packageManager.canRequestPackageInstalls()) {
            Toast.makeText(app, "Izinkan ROBIT untuk menginstal aplikasi, lalu tekan Instal lagi.", Toast.LENGTH_LONG).show()
            try {
                val intent = Intent(
                    Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:${app.packageName}")
                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                app.startActivity(intent)
            } catch (_: Throwable) { }
            return
        }
        try {
            val uri = FileProvider.getUriForFile(app, "${app.packageName}.fileprovider", file)
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            app.startActivity(intent)
        } catch (e: Throwable) {
            CrashLog.append(app, "update.install", e)
            Toast.makeText(app, "Gagal membuka pemasang APK: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    fun resetDownloadState() {
        if (!downloading) _downloadState.value = UpdateDownloadState.Idle
    }

    private fun openFollowingRedirects(startUrl: String, version: String): HttpURLConnection {
        var current = startUrl
        repeat(6) {
            val parsed = URL(current)
            if (!parsed.protocol.equals("https", ignoreCase = true)) {
                throw IllegalStateException("URL unduhan wajib menggunakan HTTPS.")
            }
            val c = parsed.openConnection() as HttpURLConnection
            c.instanceFollowRedirects = false
            c.connectTimeout = 15_000
            c.readTimeout = 30_000
            c.setRequestProperty("User-Agent", "ROBIT/$version github.com/nurzenzayn-bot/ROBIT")
            val code = c.responseCode
            if (code in 301..308) {
                val loc = c.getHeaderField("Location")
                c.disconnect()
                if (loc.isNullOrBlank()) throw IllegalStateException("Redirect tanpa lokasi tujuan.")
                current = URL(parsed, loc).toString()
            } else {
                return c
            }
        }
        throw IllegalStateException("Terlalu banyak redirect.")
    }

    private fun verifyApkSignature(ctx: Context, apk: File): Boolean {
        return try {
            val pm = ctx.packageManager
            val flags = android.content.pm.PackageManager.GET_SIGNING_CERTIFICATES
            val archiveInfo = pm.getPackageArchiveInfo(apk.absolutePath, flags) ?: return false
            if (archiveInfo.packageName != ctx.packageName) return false

            val currentInfo = pm.getPackageInfo(ctx.packageName, flags)
            val archiveSigners = archiveInfo.signingInfo?.apkContentsSigners
                ?.map { it.toCharsString() }?.toSet()
            val currentSigners = currentInfo.signingInfo?.apkContentsSigners
                ?.map { it.toCharsString() }?.toSet()
            !archiveSigners.isNullOrEmpty() && archiveSigners == currentSigners
        } catch (_: Exception) {
            false
        }
    }

    private fun updatesDir(ctx: Context): File = File(ctx.cacheDir, "updates").apply { mkdirs() }

    private fun safeVersion(version: String): String =
        version.replace(Regex("[^a-zA-Z0-9._-]"), "_")

    private fun apkFile(ctx: Context, version: String): File =
        File(updatesDir(ctx), "robit-update-${safeVersion(version)}.apk")

    private fun ensureChannel(ctx: Context) {
        if (Build.VERSION.SDK_INT >= 26) {
            val nm = ctx.getSystemService(NotificationManager::class.java) ?: return
            val ch = NotificationChannel(CH_UPDATE, "Pembaruan ROBIT", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "Notifikasi saat versi baru ROBIT tersedia di GitHub"
            }
            nm.createNotificationChannel(ch)
        }
    }

    private fun showAvailableNotification(ctx: Context, version: String, notes: String) {
        try {
            ensureChannel(ctx)
            val nm = ctx.getSystemService(NotificationManager::class.java) ?: return
            val pi = PendingIntent.getActivity(
                ctx, ID_NOTIF_AVAILABLE,
                Intent(ctx, MainActivity::class.java).apply {
                    putExtra("open_update", true)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val text = if (notes.isNotBlank()) "Ketuk untuk mengunduh & instal langsung di aplikasi." else "ROBIT v$version siap diunduh langsung di aplikasi."
            val n = NotificationCompat.Builder(ctx, CH_UPDATE)
                .setSmallIcon(R.drawable.ic_download)
                .setContentTitle("Update ROBIT v$version tersedia")
                .setContentText(text)
                .setContentIntent(pi)
                .setAutoCancel(true)
                .build()
            nm.notify(ID_NOTIF_AVAILABLE, n)
        } catch (_: Throwable) { }
    }

    private fun showDownloadNotification(ctx: Context, version: String, pct: Int) {
        try {
            ensureChannel(ctx)
            val nm = ctx.getSystemService(NotificationManager::class.java) ?: return
            val builder = NotificationCompat.Builder(ctx, CH_UPDATE)
                .setSmallIcon(R.drawable.ic_download)
                .setContentTitle("Mengunduh ROBIT v$version")
                .setContentText(if (pct >= 0) "$pct%" else "Mengunduh...")
                .setOngoing(true)
                .setSilent(true)
                .setProgress(100, pct.coerceAtLeast(0), pct < 0)
            nm.notify(ID_NOTIF_DOWNLOAD, builder.build())
        } catch (_: Throwable) { }
    }

    private fun showReadyNotification(ctx: Context, version: String, file: File) {
        try {
            ensureChannel(ctx)
            val nm = ctx.getSystemService(NotificationManager::class.java) ?: return
            val installIntent = Intent(Intent.ACTION_VIEW).apply {
                val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", file)
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val pi = PendingIntent.getActivity(
                ctx, ID_NOTIF_DOWNLOAD, installIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val n = NotificationCompat.Builder(ctx, CH_UPDATE)
                .setSmallIcon(R.drawable.ic_download)
                .setContentTitle("ROBIT v$version siap dipasang")
                .setContentText("Ketuk untuk memulai instalasi pembaruan.")
                .setContentIntent(pi)
                .setAutoCancel(true)
                .build()
            nm.notify(ID_NOTIF_DOWNLOAD, n)
        } catch (_: Throwable) { }
    }

    private fun cancelDownloadNotification(ctx: Context) {
        try {
            ctx.getSystemService(NotificationManager::class.java)?.cancel(ID_NOTIF_DOWNLOAD)
        } catch (_: Throwable) { }
    }
}
