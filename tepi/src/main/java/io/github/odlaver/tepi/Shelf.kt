package io.github.odlaver.tepi

import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import android.text.format.Formatter
import android.webkit.MimeTypeMap
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

// file: our copy; uri: it lives elsewhere
class ShelfItem(
    val id: Long, val text: String?, val name: String?, val mime: String?, val file: String?,
    val uri: String? = null, val way: Int = OWN, val peer: String = "", val size: Long = 0L,
) {
    val isText get() = text != null

    // Sent from a share: record only
    val opens get() = file != null || uri != null

    companion object {
        const val OWN = 0
        const val IN = 1
        const val OUT = 2
    }
}

// Rak: shared text, files, and laptop transfers
class Shelf(private val context: Context) {
    private val dir = File(context.filesDir, "shelf").apply { mkdirs() }
    private val sp = context.getSharedPreferences("shelf", Context.MODE_PRIVATE)

    // Drawn every frame; parsed on change
    private var raw: String? = null
    private var parsed: List<ShelfItem> = emptyList()

    fun all(): List<ShelfItem> {
        val now = sp.getString("items", "[]")
        if (now === raw) return parsed
        val arr = try { JSONArray(now) } catch (_: Exception) { JSONArray() }
        parsed = (0 until arr.length()).mapNotNull { i ->
            arr.optJSONObject(i)?.let { o ->
                fun opt(k: String) = if (o.has(k)) o.optString(k) else null
                ShelfItem(o.optLong("id"), opt("text"), opt("name"), opt("mime"), opt("file"), opt("uri"), o.optInt("way"), o.optString("peer"), o.optLong("size"))
            }
        }
        raw = now
        return parsed
    }

    fun addText(text: String) {
        if (text.isBlank()) return
        put(ShelfItem(stamp(), text.take(100_000), null, null, null)) { it.text == text }
    }

    // A file that stays where it is
    fun addLink(name: String, mime: String, uri: Uri?, size: Long, way: Int, peer: String) =
        put(ShelfItem(stamp(), null, name, mime, null, uri?.toString(), way, peer, size)) { uri != null && it.uri == uri.toString() }

    // Mark the item as sent
    fun sent(id: Long, peer: String) = synchronized(LOCK) {
        save(all().map { if (it.id == id) ShelfItem(it.id, it.text, it.name, it.mime, it.file, it.uri, ShelfItem.OUT, peer, it.size) else it })
    }

    private fun put(item: ShelfItem, same: (ShelfItem) -> Boolean = { false }) = synchronized(LOCK) { save(listOf(item) + all().filterNot(same)) }

    // Ids name files too: never twice
    private fun stamp(): Long = synchronized(LOCK) {
        last = maxOf(System.currentTimeMillis(), last + 1)
        last
    }

    // Copied in; the source may vanish
    fun addFile(uri: Uri, peer: String = ""): ShelfItem? {
        val cr = context.contentResolver
        var name = uri.lastPathSegment ?: "file"
        var size = -1L
        try {
            cr.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    c.getString(0)?.let { name = it }
                    if (!c.isNull(1)) size = c.getLong(1)
                }
            }
        } catch (_: Exception) { }
        if (size > MAX_BYTES) return null
        val id = stamp()
        val out = File(dir, id.toString())
        try {
            val input = cr.openInputStream(uri) ?: return null
            input.use { inp ->
                out.outputStream().use { o ->
                    val buf = ByteArray(64 * 1024)
                    var total = 0L
                    while (true) {
                        val n = inp.read(buf)
                        if (n < 0) break
                        total += n
                        if (total > MAX_BYTES) break
                        o.write(buf, 0, n)
                    }
                    if (total > MAX_BYTES) { out.delete(); return null }
                }
            }
        } catch (_: Exception) { out.delete(); return null }
        val way = if (peer.isEmpty()) ShelfItem.OWN else ShelfItem.IN
        val mime = cr.getType(uri) ?: MimeTypeMap.getSingleton().getMimeTypeFromExtension(name.substringAfterLast('.', "").lowercase())
        return ShelfItem(id, null, name.replace('/', '_'), mime ?: "application/octet-stream", out.name, null, way, peer, out.length()).also { put(it) }
    }

    fun remove(item: ShelfItem) = synchronized(LOCK) {
        forget(item)
        save(all().filterNot { it.id == item.id })
    }

    // Our copy or our lasting grant
    private fun forget(item: ShelfItem) {
        item.file?.let { File(dir, it).delete() }
        item.uri?.let { try { context.contentResolver.releasePersistableUriPermission(Uri.parse(it), Intent.FLAG_GRANT_READ_URI_PERMISSION) } catch (_: Exception) { } }
    }

    // Moved or deleted files answer false
    fun there(item: ShelfItem): Boolean {
        val u = uriOf(item) ?: return false
        return try { context.contentResolver.query(u, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { it.moveToFirst() } == true } catch (_: Exception) { false }
    }

    // "From the laptop · 2.8 MB · 19:41"
    fun about(item: ShelfItem): String {
        val kind = context.getString(when {
            item.isText -> R.string.shelf_kind_text
            item.way == ShelfItem.IN -> R.string.shelf_from_laptop
            item.way == ShelfItem.OUT -> R.string.shelf_to_laptop
            else -> R.string.shelf_kind_file
        })
        val at = Words.stamp(context, item.id)
        return if (item.size > 0) "$kind · ${Formatter.formatShortFileSize(context, item.size)} · $at" else "$kind · $at"
    }

    fun copy(item: ShelfItem) {
        val cm = context.getSystemService(ClipboardManager::class.java)
        if (item.isText) cm.setPrimaryClip(ClipData.newPlainText("Tepi", item.text))
        else uriOf(item)?.let { cm.setPrimaryClip(ClipData.newUri(context.contentResolver, item.name, it)) }
    }

    fun openIntent(item: ShelfItem): Intent =
        Intent(Intent.ACTION_VIEW).setDataAndType(uriOf(item), item.mime).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)

    fun shareIntent(item: ShelfItem): Intent {
        val send = Intent(Intent.ACTION_SEND)
        if (item.isText) send.setType("text/plain").putExtra(Intent.EXTRA_TEXT, item.text)
        else send.setType(item.mime).putExtra(Intent.EXTRA_STREAM, uriOf(item)).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        return Intent.createChooser(send, null)
    }

    fun uriOf(item: ShelfItem): Uri? =
        if (item.file != null) Uri.parse("content://${context.packageName}.shelf/${item.file}") else item.uri?.let { Uri.parse(it) }

    // Copies and records are counted apart
    private fun save(list: List<ShelfItem>) {
        var mine = 0
        var links = 0
        val keep = list.filter { (if (it.isText || it.file != null) ++mine else ++links) <= MAX_ITEMS }
        if (keep.size < list.size) for (gone in list) if (gone !in keep) forget(gone)
        val arr = JSONArray()
        for (i in keep) {
            val o = JSONObject().put("id", i.id)
            i.text?.let { o.put("text", it) }
            i.name?.let { o.put("name", it) }
            i.mime?.let { o.put("mime", it) }
            i.file?.let { o.put("file", it) }
            i.uri?.let { o.put("uri", it) }
            if (i.way != ShelfItem.OWN) o.put("way", i.way).put("peer", i.peer)
            if (i.size > 0) o.put("size", i.size)
            arr.put(o)
        }
        sp.edit().putString("items", arr.toString()).apply()
    }

    companion object {
        const val MAX_BYTES = 25L * 1024 * 1024
        const val MAX_ITEMS = 20

        // Main and the laptop thread both write
        private val LOCK = Any()
        private var last = 0L
    }
}

// Shelf files, read-only, by grant
class ShelfProvider : ContentProvider() {
    override fun onCreate() = true

    private fun file(uri: Uri): File? {
        val name = uri.lastPathSegment ?: return null
        if (!name.all { it.isDigit() }) return null
        return File(File(context!!.filesDir, "shelf"), name).takeIf { it.exists() }
    }

    private fun item(uri: Uri) = Shelf(context!!).all().firstOrNull { it.file == uri.lastPathSegment }

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor? {
        if (mode != "r") return null
        val f = file(uri) ?: return null
        return ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY)
    }

    override fun getType(uri: Uri) = item(uri)?.mime

    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor? {
        val f = file(uri) ?: return null
        val c = MatrixCursor(arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE))
        c.addRow(arrayOf<Any>(item(uri)?.name ?: f.name, f.length()))
        return c
    }

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?) = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?) = 0
}
