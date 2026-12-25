package com.robit.id.overlay.tepi

import android.content.Context
import android.net.Uri
import com.robit.id.data.ModulePrefs
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

/**
 * Optional, toggleable local-network desktop pairing bridge (disabled by default
 * to keep core ROBIT lean). Parses QR pairing URIs (robit://pair?... or tepi://pair?...)
 * and forwards OTP/notifications/files only when enabled and paired.
 */
object TepiDesktopBridge {
    private val worker = Executors.newSingleThreadExecutor()

    data class PairPayload(val host: String, val port: Int, val code: String)

    fun parseQrUri(raw: String): PairPayload? {
        return try {
            val uri = Uri.parse(raw.trim())
            val scheme = uri.scheme?.lowercase().orEmpty()
            if (scheme != "robit" && scheme != "tepi") return null
            val host = uri.getQueryParameter("host")?.trim().orEmpty()
            val port = uri.getQueryParameter("port")?.toIntOrNull() ?: 47890
            val code = uri.getQueryParameter("code")?.trim().orEmpty()
            if (host.isBlank() || code.length < 6) return null
            PairPayload(host, port.coerceIn(1, 65535), code)
        } catch (_: Throwable) {
            null
        }
    }

    fun savePairing(ctx: Context, payload: PairPayload) {
        val p = ModulePrefs(ctx)
        p.tepiDesktopHost = payload.host
        p.tepiDesktopPort = payload.port
        p.tepiDesktopCode = payload.code
        p.tepiDesktopEnabled = true
    }

    fun unpair(ctx: Context) {
        val p = ModulePrefs(ctx)
        p.tepiDesktopHost = ""
        p.tepiDesktopCode = ""
        p.tepiDesktopEnabled = false
    }

    fun isPaired(ctx: Context): Boolean {
        val p = ModulePrefs(ctx)
        return p.tepiDesktopEnabled && p.tepiDesktopHost.isNotBlank() && p.tepiDesktopCode.isNotBlank()
    }

    fun forwardEvent(ctx: Context, type: String, title: String, body: String, otp: String? = null) {
        val p = ModulePrefs(ctx)
        if (!p.tepiDesktopEnabled || p.tepiDesktopHost.isBlank() || p.tepiDesktopCode.isBlank()) return
        if (type == "otp" && !p.tepiDesktopFwdOtp) return
        if (type == "notif" && !p.tepiDesktopFwdNotif) return
        val endpoint = "http://${p.tepiDesktopHost}:${p.tepiDesktopPort}/api/robit/event"
        val code = p.tepiDesktopCode
        worker.execute {
            var conn: HttpURLConnection? = null
            try {
                conn = URL(endpoint).openConnection() as HttpURLConnection
                conn.requestMethod = "POST"
                conn.connectTimeout = 3500
                conn.readTimeout = 3500
                conn.doOutput = true
                conn.setRequestProperty("Content-Type", "application/json")
                conn.setRequestProperty("X-Robit-Code", code)
                val payload = JSONObject()
                    .put("type", type)
                    .put("title", title)
                    .put("body", body)
                    .apply { if (!otp.isNullOrBlank()) put("otp", otp) }
                    .toString()
                conn.outputStream.use { it.write(payload.toByteArray(Charsets.UTF_8)) }
                conn.responseCode
            } catch (_: Throwable) {
            } finally {
                conn?.disconnect()
            }
        }
    }
}
