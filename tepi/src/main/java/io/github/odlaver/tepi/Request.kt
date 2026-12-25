package io.github.odlaver.tepi

import android.content.Intent
import android.graphics.Typeface
import android.view.Gravity
import android.widget.LinearLayout

// Full request; Allow below its last line
class Request : Page() {
    private val id get() = intent.getIntExtra(Confirm.ID, -1)
    private var open = false
    private var sent = false

    private fun ask() = Listener.instance?.pc?.asks?.firstOrNull { it.id == id }

    // The laptop may answer first
    private val poll = object : Runnable {
        override fun run() {
            if (open && ask() == null) rebuild()
            if (open) col.postDelayed(this, 1000)
        }
    }

    override fun onResume() {
        super.onResume()
        if (sent && ask() == null) finish() else poll.run()
    }

    override fun onPause() {
        col.removeCallbacks(poll)
        super.onPause()
    }

    override fun build() {
        val it = ask()
        open = it != null
        if (it == null) {
            header(getString(R.string.laptop))
            note(getString(R.string.request_gone))
            return
        }
        header(getString(R.string.agent_asks, it.agent, it.tool))
        val about = (listOf(it.project, it.note) + it.flags).filter { s -> s.isNotEmpty() }.joinToString(" · ")
        if (about.isNotEmpty()) note(about)
        val g = group()
        g.addView(text(it.detail.ifEmpty { it.key }, 13f, ink).apply {
            typeface = Typeface.MONOSPACE
            setTextIsSelectable(true)
            setPadding(dpi(14f), dpi(12f), dpi(14f), dpi(12f))
        })
        if (it.cut) note(getString(R.string.request_cut))
        val acts = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        acts.addView(button(getString(R.string.deny), false, Icon.Close) { Listener.instance?.pc?.decide(id, "deny"); finish() })
        if (!it.cut) acts.addView(button(getString(R.string.allow), icon = Icon.Check) {
            sent = true
            startActivity(Intent(this, Confirm::class.java).putExtra(Confirm.ID, id).putExtra(Confirm.WHAT, it.key).putExtra(Confirm.SEEN, true))
        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { marginStart = dpi(8f) })
        col.addView(acts, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = dpi(16f) })
    }
}
