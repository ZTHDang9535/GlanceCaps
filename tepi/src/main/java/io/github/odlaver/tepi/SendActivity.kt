package io.github.odlaver.tepi

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import android.widget.Toast
import java.io.File

// Files from this phone to the laptop
object Sender {
    // Cloud files open slowly: never on main
    fun parcel(ctx: Context, uri: Uri, kept: Boolean, item: Long = 0L): Parcel? {
        val cr = ctx.contentResolver
        var name = uri.lastPathSegment ?: "file"
        var size = -1L
        return try {
            cr.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    c.getString(0)?.let { name = it }
                    if (!c.isNull(1)) size = c.getLong(1)
                }
            }
            var fd = try { cr.openFileDescriptor(uri, "r") } catch (_: Exception) { null }
            if (fd != null && size < 0) size = fd.statSize
            if (fd == null || size < 0) {
                fd?.close()
                fd = spool(ctx, uri) ?: return null
                size = fd.statSize
            }
            Parcel(name, size, cr.getType(uri) ?: "application/octet-stream", if (kept) uri else null, fd, item)
        } catch (_: Exception) { null }
    }

    // Unknown length: copied once to measure it
    private fun spool(ctx: Context, uri: Uri): ParcelFileDescriptor? {
        val dir = File(ctx.cacheDir, "out").apply { mkdirs() }
        val f = File.createTempFile("send", null, dir)
        try {
            val whole = ctx.contentResolver.openInputStream(uri)?.use { i -> f.outputStream().use { o -> copy(i, o) } } == true
            return if (whole) ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY) else null
        } finally { f.delete() }
    }

    private fun copy(i: java.io.InputStream, o: java.io.OutputStream): Boolean {
        val buf = ByteArray(64 * 1024)
        var n = 0L
        while (true) {
            val r = i.read(buf)
            if (r < 0) return true
            n += r
            if (n > Pc.MAX) return false
            o.write(buf, 0, r)
        }
    }

    // The island shows progress from here
    fun send(ctx: Context, list: List<Parcel>) {
        val pc = Listener.instance?.pc
        if (pc == null || !pc.linked || list.isEmpty()) {
            for (p in list) p.close()
            Toast.makeText(ctx, ctx.getString(R.string.pc_send_failed), Toast.LENGTH_SHORT).show()
            return
        }
        for (p in list) pc.put(p)
        if (!Listener.showsMoves()) Toast.makeText(ctx, ctx.getString(R.string.pc_sending), Toast.LENGTH_SHORT).show()
    }

    // A shelf file, sent from the island
    fun item(ctx: Context, shelf: Shelf, item: ShelfItem) {
        val app = ctx.applicationContext
        Thread({
            val p = shelf.uriOf(item)?.let { parcel(app, it, item.uri != null, item.id) }
            android.os.Handler(app.mainLooper).post { send(app, listOfNotNull(p)) }
        }, "pc open").start()
    }
}

// Opens files, then hands them on
abstract class Sending : Activity() {
    protected fun hand(uris: List<Uri>, kept: Boolean) {
        val app = applicationContext
        Thread({
            val list = uris.mapNotNull { Sender.parcel(app, it, kept) }
            // Grants end with this activity
            runOnUiThread { Sender.send(app, list); finish() }
        }, "pc open").start()
    }
}

// Share sheet: "Send to laptop"; enabled only while paired
class SendActivity : Sending() {
    @Suppress("DEPRECATION")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val i = intent
        val uris: List<Uri> = when (i?.action) {
            Intent.ACTION_SEND -> listOfNotNull(if (Build.VERSION.SDK_INT >= 33) i.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java) else i.getParcelableExtra(Intent.EXTRA_STREAM))
            Intent.ACTION_SEND_MULTIPLE -> (if (Build.VERSION.SDK_INT >= 33) i.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java) else i.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM)).orEmpty()
            else -> emptyList()
        }
        hand(uris, false)
    }
}

// In-app picker for sending files
class PickSendActivity : Sending() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState != null) return
        val pick = Intent(Intent.ACTION_OPEN_DOCUMENT)
            .addCategory(Intent.CATEGORY_OPENABLE)
            .setType("*/*")
            .putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
        try {
            @Suppress("DEPRECATION")
            startActivityForResult(pick, PICK)
        } catch (_: Exception) {
            finish()
        }
    }

    @Deprecated("Platform callback")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        @Suppress("DEPRECATION")
        super.onActivityResult(requestCode, resultCode, data)
        val uris = ArrayList<Uri>()
        if (requestCode == PICK && resultCode == RESULT_OK && data != null) {
            data.clipData?.let { c -> for (k in 0 until c.itemCount) c.getItemAt(k).uri?.let { uris.add(it) } }
            if (uris.isEmpty()) data.data?.let { uris.add(it) }
        }
        if (uris.isEmpty()) { finish(); return }
        // Kept, so the shelf can reopen them
        for (u in uris) try { contentResolver.takePersistableUriPermission(u, Intent.FLAG_GRANT_READ_URI_PERMISSION) } catch (_: Exception) { }
        val held = contentResolver.persistedUriPermissions.map { it.uri }
        hand(uris, uris.all { it in held })
    }

    companion object {
        private const val PICK = 41
    }
}
