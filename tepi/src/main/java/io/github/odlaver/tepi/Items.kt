package io.github.odlaver.tepi

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.graphics.Outline
import android.os.Build
import android.view.View
import android.view.ViewOutlineProvider
import android.widget.ImageView

// Notes or shelf; rows open actions
class Items : Page() {
    private class Act(val label: Int, val icon: Icon, val run: () -> Unit)

    private var thumbs: Thumbs? = null
    private val waiting = ArrayList<Pair<ShelfItem, ImageView>>()

    override fun build() {
        waiting.clear()
        if (intent.getStringExtra(MODE) == SHELF) shelf() else notes()
    }

    override fun onDestroy() {
        thumbs?.close()
        super.onDestroy()
    }

    private fun notes() {
        val notes = Notes(this)
        header(getString(R.string.notes))
        addButton(button(getString(R.string.note_new), icon = Icon.Plus) { Listener.instance?.command("note"); finish() }, 12f)
        val list = notes.all()
        if (list.isEmpty()) { note(getString(R.string.notes_empty)); return }
        label(getString(R.string.notes_count, list.size))
        val g = group()
        for (n in list) {
            val at = Words.stamp(this, n.at)
            val about = if (n.pinned) "${getString(R.string.note_pinned)} · $at" else at
            row(g, brief(n.text), about, icon = if (n.pinned) Icon.Tack else Icon.Note, key = "note-${n.at}") {
                acts(getString(R.string.note_one), about, n.text, listOf(
                    Act(R.string.copy, Icon.Copy) { copy(n.text) },
                    Act(R.string.share, Icon.Share) { share(n.text) },
                    Act(if (n.pinned) R.string.unpin else R.string.pin, Icon.Tack) { notes.pin(n); rebuild() },
                    Act(R.string.delete, Icon.Trash) { notes.remove(n); rebuild() },
                ))
            }
        }
    }

    private fun shelf() {
        val shelf = Shelf(this)
        header(getString(R.string.shelf))
        note(getString(R.string.shelf_how))
        val list = shelf.all()
        if (list.isEmpty()) { note(getString(R.string.shelf_empty)); return }
        label(getString(R.string.shelf_count, list.size))
        val g = group()
        for (it in list) {
            val title = if (it.isText) brief(it.text!!) else it.name ?: "file"
            row(g, title, shelf.about(it), lead = tile(shelf, it), key = "item-${it.id}") {
                acts(if (it.isText) getString(R.string.shelf_kind_text) else title, shelf.about(it), it.text, choices(shelf, it))
            }
        }
    }

    private fun choices(shelf: Shelf, it: ShelfItem): List<Act> {
        val out = ArrayList<Act>()
        val there = it.isText || it.opens
        if (!it.isText && it.opens) out.add(Act(R.string.open, Icon.Open) { launch(shelf.openIntent(it)) })
        if (there) out.add(Act(R.string.copy, Icon.Copy) { shelf.copy(it); copied() })
        if (it.isText && Translator.available(this)) out.add(Act(R.string.translate, Icon.Globe) {
            if (!Translator.offer(this, it.text!!)) toast(getString(R.string.tr_failed))
        })
        if (!it.isText && it.opens && Listener.instance?.pc?.linked == true) out.add(Act(R.string.send_to_laptop, Icon.Laptop) { Sender.item(this, shelf, it) })
        if (there) out.add(Act(R.string.share, Icon.Share) { launch(shelf.shareIntent(it)) })
        out.add(Act(R.string.delete, Icon.Trash) { shelf.remove(it); rebuild() })
        return out
    }

    private fun acts(title: String, about: String, body: String?, list: List<Act>) = sheet(title, about) { rows, _, d ->
        if (body != null) rows.addView(text(body, 16f, ink).apply {
            setTextIsSelectable(true)
            setPadding(dpi(24f), dpi(4f), dpi(24f), dpi(12f))
        })
        for (a in list) row(rows, getString(a.label), icon = a.icon, go = false) { d.dismiss(); a.run() }
    }

    // Picture once loaded, icon until then
    private fun tile(shelf: Shelf, item: ShelfItem): View {
        val v = ImageView(this).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            background = glyph(item.icon()).background
            clipToOutline = true
            outlineProvider = object : ViewOutlineProvider() {
                override fun getOutline(v: View, o: Outline) = o.setRoundRect(0, 0, v.width, v.height, dp(10f))
            }
        }
        val t = thumbs ?: Thumbs(this, dpi(34f)) { fill(shelf) }.also { thumbs = it }
        waiting.add(item to v)
        t.of(item, shelf.uriOf(item))?.let { v.setImageBitmap(it) }
        return v
    }

    private fun fill(shelf: Shelf) {
        for ((item, v) in waiting) if (v.drawable == null) thumbs?.of(item, shelf.uriOf(item))?.let { v.setImageBitmap(it) }
    }

    private fun brief(s: String) = s.trim().replace('\n', ' ').let { if (it.length > LONG) it.take(LONG).trimEnd() + "…" else it }

    private fun copy(s: String) {
        getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Tepi", s))
        copied()
    }

    // Android 13 shows the copy itself
    private fun copied() { if (Build.VERSION.SDK_INT < 33) toast(getString(R.string.copied)) }

    private fun share(s: String) = launch(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, s), null))

    private fun launch(i: Intent) = try { startActivity(i) } catch (_: Exception) { toast(getString(R.string.no_app)) }

    companion object {
        const val MODE = "mode"
        const val NOTES = "notes"
        const val SHELF = "shelf"
        private const val LONG = 110
    }
}
