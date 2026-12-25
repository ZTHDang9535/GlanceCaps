package io.github.odlaver.tepi

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.GradientDrawable
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.inputmethod.EditorInfo
import android.widget.LinearLayout
import android.widget.TextView

// Which apps' notifications Tepi may read
class Apps : Page() {
    private class App(val pkg: String, val name: String) {
        var row: View? = null
        var line: View? = null
        var tile: View? = null
        var art: BitmapDrawable? = null
    }

    private class Part(val head: View, val box: LinearLayout, val apps: List<App>)

    private var query = ""
    private var ready = false
    private val parts = ArrayList<Part>()
    private lateinit var state: TextView

    override fun build() {
        header(getString(R.string.apps))
        note(getString(R.string.apps_sub))
        val search = field(getString(R.string.search)).apply {
            inputType = InputType.TYPE_CLASS_TEXT
            imeOptions = EditorInfo.IME_ACTION_DONE
        }
        search.addTextChangedListener(object : TextWatcher {
            override fun afterTextChanged(s: Editable?) { query = s.toString().trim(); sift() }
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
        })
        col.addView(search, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dpi(16f) })
        state = small(getString(R.string.apps_loading)).apply {
            setPadding(dpi(16f), dpi(20f), dpi(16f), 0)
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        }
        col.addView(state)
        work({ names() }) { lay(it) }
    }

    private fun names(): List<App> {
        val pm = packageManager
        return pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
            .distinctBy { it.activityInfo.packageName }
            .filter { it.activityInfo.packageName != packageName }
            .map { App(it.activityInfo.packageName, it.loadLabel(pm).toString()) }
            .sortedBy { it.name.lowercase() }
    }

    private fun lay(all: List<App>) {
        val seen = AppFilter.seen(prefs)
        val (recent, rest) = all.partition { it.pkg in seen }
        for ((title, apps) in listOf(R.string.apps_recent to recent, R.string.apps_all to rest)) {
            if (apps.isEmpty()) continue
            label(getString(title))
            parts.add(Part(col.getChildAt(col.childCount - 1), group(), apps))
        }
        grow(parts.flatMap { p -> p.apps.map { p to it } }.iterator())
        Thread { draw(recent + rest) }.start()
    }

    // A few rows per frame
    private fun grow(left: Iterator<Pair<Part, App>>) {
        if (isDestroyed) return
        var n = 0
        while (left.hasNext() && n++ < 10) left.next().let { (p, a) -> add(p.box, a) }
        ready = !left.hasNext()
        sift()
        if (!ready) col.postOnAnimation { grow(left) }
    }

    private fun add(g: LinearLayout, a: App) {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val tile = View(this).apply { background = a.art ?: GradientDrawable().apply { setColor(fill); cornerRadius = dp(10f) } }
        toggle(box, a.name, null, AppFilter.allowed(prefs, a.pkg), lead = tile, key = a.pkg) { AppFilter.set(prefs, a.pkg, it); Listener.instance?.recount() }
        a.line = View(this).apply { setBackgroundColor(withAlpha(ink, 24)) }
        box.addView(a.line, 0, LinearLayout.LayoutParams(MATCH_PARENT, maxOf(1, dpi(0.5f))).apply { marginStart = dpi(64f) })
        a.tile = tile
        a.row = box
        g.addView(box)
    }

    // Small copies; full launcher icons take megabytes
    private fun draw(all: List<App>) {
        val px = dpi(34f)
        for (a in all) {
            if (isDestroyed) return
            val art = try {
                val icon = packageManager.getApplicationIcon(a.pkg)
                val b = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
                icon.setBounds(0, 0, px, px)
                icon.draw(Canvas(b))
                BitmapDrawable(resources, b)
            } catch (_: Exception) { continue }
            runOnUiThread { a.art = art; a.tile?.background = art }
        }
    }

    // Search hides rows, never rebuilds them
    private fun sift() {
        var any = false
        for (p in parts) {
            var first = true
            for (a in p.apps) {
                val row = a.row ?: continue
                val hit = query.isEmpty() || a.name.contains(query, true)
                row.visibility = if (hit) View.VISIBLE else View.GONE
                if (!hit) continue
                a.line?.visibility = if (first) View.GONE else View.VISIBLE
                first = false
            }
            p.head.visibility = if (first) View.GONE else View.VISIBLE
            p.box.visibility = p.head.visibility
            any = any || !first
        }
        state.visibility = if (any) View.GONE else View.VISIBLE
        state.text = if (ready) getString(R.string.apps_none, query) else getString(R.string.apps_loading)
    }
}

// Blocked set plus apps seen posting notifications
object AppFilter {
    fun allowed(p: Prefs, pkg: String) = pkg !in blocked(p)

    fun blocked(p: Prefs): Set<String> = p.sp.getStringSet("apps.blocked", emptySet())!!

    fun set(p: Prefs, pkg: String, on: Boolean) {
        val s = HashSet(blocked(p))
        if (on) s.remove(pkg) else s.add(pkg)
        p.sp.edit().putStringSet("apps.blocked", s).apply()
    }

    fun seen(p: Prefs): Set<String> = p.sp.getStringSet("apps.seen", emptySet())!!

    fun saw(p: Prefs, pkg: String) {
        val s = seen(p)
        if (pkg in s) return
        p.sp.edit().putStringSet("apps.seen", HashSet(s).apply { add(pkg) }).apply()
    }
}
