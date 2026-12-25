package io.github.odlaver.tepi

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Size
import java.util.concurrent.Executors
import kotlin.math.max
import kotlin.math.roundToInt

// Small previews, loaded off the main thread
class Thumbs(private val ctx: Context, private val px: Int, private val ready: () -> Unit) {
    private val main = Handler(Looper.getMainLooper())
    private val pool = Executors.newSingleThreadExecutor()
    private val asked = HashSet<Long>()
    private val held = object : LinkedHashMap<Long, Bitmap>(16, 0.75f, true) {
        override fun removeEldestEntry(e: MutableMap.MutableEntry<Long, Bitmap>) = (size > MOST).also { if (it) asked.remove(e.key) }
    }

    fun close() = pool.shutdown()

    fun of(item: ShelfItem, uri: Uri?): Bitmap? {
        val still = item.mime.orEmpty().startsWith("image/")
        if (uri == null || !still && !item.mime.orEmpty().startsWith("video/")) return null
        held[item.id]?.let { return it }
        if (asked.add(item.id)) pool.execute {
            val b = try { load(uri, still) } catch (_: Exception) { null } catch (_: OutOfMemoryError) { null }
            if (b != null) main.post { held[item.id] = b; ready() }
        }
        return null
    }

    private fun load(uri: Uri, still: Boolean): Bitmap? {
        val cr = ctx.contentResolver
        // Our own provider has no thumbnails
        if (Build.VERSION.SDK_INT >= 29 && uri.authority != ctx.packageName + ".shelf") return cr.loadThumbnail(uri, Size(px, px), null)
        if (!still) return null
        if (Build.VERSION.SDK_INT >= 28) return ImageDecoder.decodeBitmap(ImageDecoder.createSource(cr, uri)) { d, info, _ ->
            val k = max(px.toFloat() / info.size.width, px.toFloat() / info.size.height).coerceAtMost(1f)
            d.setTargetSize(max(1, (info.size.width * k).roundToInt()), max(1, (info.size.height * k).roundToInt()))
            d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        }
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        cr.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, o) }
        var n = 1
        while (o.outWidth / (n * 2) >= px && o.outHeight / (n * 2) >= px) n *= 2
        val out = BitmapFactory.Options().apply { inSampleSize = n }
        return cr.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, out) }
    }

    private companion object {
        const val MOST = 24
    }
}

// Type of file, as an icon
fun ShelfItem.icon(): Icon {
    val m = mime.orEmpty()
    return when {
        isText -> if (text!!.startsWith("http://") || text.startsWith("https://")) Icon.Link else Icon.Note
        m.startsWith("image/") -> Icon.Image
        m.startsWith("video/") -> Icon.Video
        m.startsWith("audio/") -> Icon.Music
        else -> Icon.File
    }
}
