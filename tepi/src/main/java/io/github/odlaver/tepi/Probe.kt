package io.github.odlaver.tepi

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.PixelFormat
import android.os.Build
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.view.WindowManager

// Invisible sliver that detects a hidden bar
@SuppressLint("ViewConstructor")
class Probe(context: Context, private val scr: Screen, private val gone: (Boolean) -> Unit) : View(context) {
    private val wm = context.getSystemService(WindowManager::class.java)
    private val loc = IntArray(2)
    private var asked = false
    private var flat = false
    private val look = Runnable { check() }

    var on = false
        private set

    fun attach() {
        if (on) return
        val old = Build.VERSION.SDK_INT < 30
        val p = WindowManager.LayoutParams(
            1, if (old) WindowManager.LayoutParams.MATCH_PARENT else 1, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                if (old) 0 else WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        )
        p.gravity = Gravity.TOP or Gravity.LEFT
        p.title = "Tepi probe"
        if (Build.VERSION.SDK_INT >= 30) p.fitInsetsTypes = 0
        else if (Build.VERSION.SDK_INT >= 28) p.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        try { wm.addView(this, p); on = true } catch (_: Exception) { return }
        if (old) listen(true)
    }

    fun detach() {
        if (!on) return
        removeCallbacks(look)
        if (Build.VERSION.SDK_INT < 30) listen(false)
        try { wm.removeView(this) } catch (_: Exception) { }
        on = false
    }

    // Old answers expire on wake or turn
    fun ask() {
        if (!on) return
        requestApplyInsets()
        if (Build.VERSION.SDK_INT < 30) { removeCallbacks(look); post(look) }
    }

    override fun onApplyWindowInsets(insets: WindowInsets): WindowInsets {
        if (Build.VERSION.SDK_INT >= 30) gone(sense(insets, scr))
        return super.onApplyWindowInsets(insets)
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        if (Build.VERSION.SDK_INT < 30) { removeCallbacks(look); post(look) }
    }

    // Android 8-10: window grows without a bar
    private fun check() {
        getLocationOnScreen(loc)
        flat = height > 1 && loc[1] == 0 && height >= scr.h - scr.below - 1f
        gone(flat || asked)
    }

    @Suppress("DEPRECATION")
    private fun listen(on: Boolean) = setOnSystemUiVisibilityChangeListener(if (!on) null else OnSystemUiVisibilityChangeListener { v ->
        asked = v and SYSTEM_UI_FLAG_FULLSCREEN != 0
        gone(flat || asked)
    })

    companion object {
        // No bar at all means unknown
        fun sense(insets: WindowInsets, scr: Screen): Boolean {
            if (Build.VERSION.SDK_INT < 30) return false
            val seen = insets.isVisible(WindowInsets.Type.statusBars())
            if (seen) scr.sawBar()
            return scr.barKnown && !seen
        }
    }
}
