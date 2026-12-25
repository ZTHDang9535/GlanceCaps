package io.github.odlaver.tepi

import android.animation.LayoutTransition
import android.annotation.SuppressLint
import android.annotation.TargetApi
import android.content.Context
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.SystemClock
import android.text.InputType
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.window.OnBackInvokedCallback
import android.window.OnBackInvokedDispatcher
import kotlin.math.max

// Focusable card under the island for typing
@SuppressLint("ViewConstructor")
class Input(context: Context, private val type: Int, private val ui: Ui, private val grown: (Int) -> Unit) : LinearLayout(context) {
    private val wm = context.getSystemService(WindowManager::class.java)
    private var shown = false
    private var up = false
    private var wide = 0
    private var at = 0
    private val cut = Rect()
    private var done: ((String) -> Unit)? = null
    private var back: Back? = null
    // Unsent text waits for the same question
    private var draft = ""
    private var about = ""
    private var leftAt = 0L

    // False above a lock screen
    private var keep = true
    private val hint = TextView(context)
    private val field = EditText(context)
    private lateinit var cancel: TextView
    private lateinit var send: TextView

    init {
        orientation = VERTICAL
        // New lines open with the body
        layoutTransition = LayoutTransition().apply {
            enableTransitionType(LayoutTransition.CHANGING)
            setDuration(LayoutTransition.CHANGING, 200)
        }
        val p = ui.s16.toInt()
        hint.textSize = 12f
        addView(hint)
        field.textSize = 14f
        field.setPadding(p, ui.s12.toInt(), p, ui.s12.toInt())
        field.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES or InputType.TYPE_TEXT_FLAG_MULTI_LINE
        field.maxLines = 4
        field.imeOptions = EditorInfo.IME_ACTION_SEND
        field.setOnEditorActionListener { _, id, _ -> if (id == EditorInfo.IME_ACTION_SEND) { finish(true); true } else false }
        addView(field, LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = ui.s8.toInt() })
        val row = LinearLayout(context).apply { orientation = HORIZONTAL; gravity = Gravity.END }
        cancel = button(context.getString(R.string.cancel)) { field.text.clear(); finish(false) }
        send = button(context.getString(R.string.send)) { finish(true) }
        row.addView(cancel)
        row.addView(send, LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginStart = ui.s8.toInt() })
        addView(row, LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = ui.s12.toInt() })
    }

    private fun button(label: String, onClick: () -> Unit) = TextView(context).apply {
        text = label
        textSize = 13f
        typeface = android.graphics.Typeface.DEFAULT_BOLD
        gravity = Gravity.CENTER
        minHeight = ui.dp(44f).toInt()
        minWidth = ui.dp(72f).toInt()
        setPadding(ui.s16.toInt(), 0, ui.s16.toInt(), 0)
        isFocusable = true
        setOnClickListener { onClick() }
    }

    // Theme can change at any time
    fun paint() {
        hint.setTextColor(ui.sub)
        field.setTextColor(ui.ink)
        field.setHintTextColor(ui.faint)
        field.background = GradientDrawable().apply { setColor(ui.fill); cornerRadius = ui.radiusButton }
        cancel.setTextColor(ui.ink)
        cancel.background = GradientDrawable().apply { setColor(ui.fill); cornerRadius = ui.radiusButton }
        send.setTextColor(ui.surface)
        send.background = GradientDrawable().apply { setColor(ui.ink); cornerRadius = ui.radiusButton }
    }

    // Height it needs, before it shows
    fun fill(hintText: String, initial: String, width: Int, keep: Boolean): Int {
        paint()
        this.keep = keep
        val fresh = keep && SystemClock.elapsedRealtime() - leftAt < DRAFT_MS
        hint.text = hintText
        field.setText(if (initial.isEmpty() && fresh && about == hintText) draft else initial)
        field.setSelection(field.length())
        fit(width)
        layout(0, 0, measuredWidth, measuredHeight)
        return measuredHeight
    }

    fun fit(width: Int): Int {
        wide = width
        measure(MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED))
        return measuredHeight
    }

    fun show(x: Int, y: Int, onDone: (String) -> Unit) {
        val lp = WindowManager.LayoutParams(
            wide, WindowManager.LayoutParams.WRAP_CONTENT, type,
            // Touches outside reach the island and apps
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.LEFT
            this.x = x
            this.y = y
            softInputMode = WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE or WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING
            title = "Tepi input"
            // Same origin as the island
            if (Build.VERSION.SDK_INT >= 30) { layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS; fitInsetsTypes = 0 }
            else if (Build.VERSION.SDK_INT >= 28) layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            steady()
        }
        at = y
        // Refused window counts as cancelled
        try { wm.addView(this, lp) } catch (_: Exception) { onDone(""); return }
        done = onDone
        up = true
        shown = true
        if (Build.VERSION.SDK_INT >= 33) back = Back(this) { finish(false) }
        field.requestFocus()
        field.postDelayed({
            context.getSystemService(InputMethodManager::class.java).showSoftInput(field, InputMethodManager.SHOW_IMPLICIT)
        }, 120)
    }

    // The screen turned under it
    fun move(x: Int, y: Int) {
        val lp = layoutParams as? WindowManager.LayoutParams ?: return
        if (!shown) return
        lp.width = wide
        lp.x = x
        lp.y = y
        at = y
        try { wm.updateViewLayout(this, lp) } catch (_: Exception) { }
    }

    // Faded, and cut at the body's edge
    fun reveal(a: Float, floor: Float) {
        alpha = a
        cut.set(0, 0, width, max(0, floor.toInt() - at))
        clipBounds = if (cut.bottom >= height) null else cut
    }

    // Another line of text
    override fun onSizeChanged(w: Int, h: Int, oldW: Int, oldH: Int) {
        if (shown && oldH > 0 && h != oldH) post { grown(h) }
    }

    private fun finish(send: Boolean) {
        if (!shown) return
        shown = false
        if (Build.VERSION.SDK_INT >= 33) back?.off()
        back = null
        val typed = field.text.toString()
        val text = if (send) typed.trim() else ""
        if (keep) {
            draft = if (send) "" else typed
            about = hint.text.toString()
            leftAt = SystemClock.elapsedRealtime()
        }
        context.getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(field.windowToken, 0)
        // Fades with the island's content
        postDelayed(off, 120)
        val cb = done
        done = null
        cb?.invoke(text)
    }

    private val off = Runnable {
        if (up) try { wm.removeViewImmediate(this) } catch (_: Exception) { }
        up = false
    }

    fun leave() = finish(false)

    fun close() {
        leave()
        removeCallbacks(off)
        off.run()
    }

    // Android 15 and older still send this
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.keyCode == KeyEvent.KEYCODE_BACK && event.action == KeyEvent.ACTION_UP) { finish(false); return true }
        return super.dispatchKeyEvent(event)
    }

    private companion object {
        const val DRAFT_MS = 10 * 60_000L
    }
}

// Back on Android 13 and up
@TargetApi(33)
private class Back(view: View, done: () -> Unit) {
    private val call = OnBackInvokedCallback { done() }
    private val from = view.findOnBackInvokedDispatcher()

    init { from?.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_OVERLAY, call) }

    fun off() { from?.unregisterOnBackInvokedCallback(call) }
}
