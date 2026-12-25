/*
 * Adapted from Tepi untuk Android (https://github.com/odlaver/tepi-android)
 * Copyright (c) 2026 R. Revaldo Vabiansyah (odlaver)
 * Licensed under the MIT License.
 */
package com.robit.id.overlay.tepi

import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.text.TextPaint
import android.text.TextUtils
import android.view.Choreographer
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import com.robit.id.CrashLog
import com.robit.id.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Hardware-accelerated Dynamic Island overlay view styled after Tepi,
 * synchronized reactively via TepiStateHub StateFlows and animated with
 * damped springs on Choreographer (0 FPS when idle).
 */
@SuppressLint("ViewConstructor")
class TepiOverlayEngine(
    private val hostCtx: Context,
    private val windowType: Int,
) : View(hostCtx) {

    private val wm = hostCtx.getSystemService(WindowManager::class.java)
    private val main = Handler(Looper.getMainLooper())
    private val density = resources.displayMetrics.density
    private val touchSlop = ViewConfiguration.get(hostCtx).scaledTouchSlop
    private val longPressTimeout = ViewConfiguration.getLongPressTimeout().toLong()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private var config = TepiStateHub.config.value
    private var media = TepiStateHub.media.value
    private var alert = TepiStateHub.alert.value
    private var systemEvent = TepiStateHub.systemEvent.value
    private var assistant = TepiStateHub.assistant.value
    private var hiddenUntilMs = TepiStateHub.hiddenUntilMs.value

    private var mode = TepiCapsuleMode.COLLAPSED
    private var activeCard = TepiActiveCard.MEDIA
    private var attached = false
    private var screenOff = false

    // Spring-animated dimensions (px relative to window)
    private val sprW = TepiSpring(dp(86f), 0.3f)
    private val sprH = TepiSpring(dp(26f), 0.3f)
    private val sprR = TepiSpring(dp(13f), 0.25f)
    private val sprAlpha = TepiSpring(1f, 0.01f)

    private var animating = false
    private var lastFrameNs = 0L
    private var animPhase = 0f

    // Reusable drawing primitives
    private val pillRect = RectF()
    private val clipPath = Path()
    private val tempRect = RectF()
    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val accentPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val iconPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val barPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }
    private val subPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(190, 226, 232, 240)
        typeface = Typeface.DEFAULT
    }
    private val btnPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }

    // Touch hitboxes inside expanded panel (in view px)
    private val hitPrev = RectF()
    private val hitPlay = RectF()
    private val hitNext = RectF()
    private val hitDismiss = RectF()
    private val hitAction1 = RectF()
    private val hitAction2 = RectF()
    private val hitAction3 = RectF()
    private val hitAction4 = RectF()

    // Touch tracking
    private var downX = 0f
    private var downY = 0f
    private var downTime = 0L
    private var dragging = false
    private var longPressed = false

    private val autoCollapse = Runnable {
        if (mode == TepiCapsuleMode.EXPANDED) {
            mode = if (hasActiveContent()) TepiCapsuleMode.COMPACT else TepiCapsuleMode.COLLAPSED
            syncTargets()
        }
    }

    private val longPressTask = Runnable {
        if (!dragging) {
            longPressed = true
            performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
            activeCard = TepiActiveCard.QUICK_MENU
            mode = TepiCapsuleMode.EXPANDED
            syncTargets(TepiTune.OPEN)
            armAutoCollapse(9000L)
        }
    }

    private val lp = WindowManager.LayoutParams(
        WindowManager.LayoutParams.WRAP_CONTENT,
        WindowManager.LayoutParams.WRAP_CONTENT,
        windowType,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
            WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH or
            WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
        PixelFormat.TRANSLUCENT,
    ).apply {
        gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
        title = "ROBIT_Tepi_Capsule"
        if (Build.VERSION.SDK_INT >= 30) {
            layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            fitInsetsTypes = 0
        } else if (Build.VERSION.SDK_INT >= 28) {
            layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
    }

    private val frameCallback = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            val dt = if (lastFrameNs == 0L) 1f / 60f else ((frameTimeNanos - lastFrameNs) / 1_000_000_000f)
            lastFrameNs = frameTimeNanos

            val movingW = sprW.step(dt)
            val movingH = sprH.step(dt)
            val movingR = sprR.step(dt)
            val movingA = sprAlpha.step(dt)

            val needWave = shouldAnimateWave()
            if (needWave) {
                animPhase += dt * 4.8f
            }

            updateWindowSizeIfNeeded()
            invalidate()

            if (movingW || movingH || movingR || movingA || needWave) {
                Choreographer.getInstance().postFrameCallback(this)
            } else {
                animating = false
                lastFrameNs = 0L
            }
        }
    }

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            screenOff = intent?.action == Intent.ACTION_SCREEN_OFF
            visibility = if (screenOff) INVISIBLE else VISIBLE
            if (screenOff) {
                stopAnim()
            } else {
                syncTargets()
            }
        }
    }

    private var lastWinW = 0
    private var lastWinH = 0
    private var lastWinX = Int.MIN_VALUE
    private var lastWinY = Int.MIN_VALUE

    fun attach(): Boolean {
        if (attached) return true
        return try {
            val screenW = resources.displayMetrics.widthPixels
            sprW.snap(dp(config.idleWidthDp))
            sprH.snap(dp(config.idleHeightDp))
            sprR.snap(dp(config.idleHeightDp / 2f))
            lp.x = dp(config.offsetXDp).toInt()
            lp.y = dp(config.offsetYDp).toInt()
            lp.width = dp(config.idleWidthDp).toInt().coerceIn(1, screenW)
            lp.height = dp(config.idleHeightDp).toInt().coerceAtLeast(1)
            lastWinW = lp.width
            lastWinH = lp.height
            lastWinX = lp.x
            lastWinY = lp.y

            wm.addView(this, lp)
            attached = true

            val filter = IntentFilter().apply {
                addAction(Intent.ACTION_SCREEN_OFF)
                addAction(Intent.ACTION_SCREEN_ON)
            }
            if (Build.VERSION.SDK_INT >= 33) {
                hostCtx.registerReceiver(screenReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
            } else {
                hostCtx.registerReceiver(screenReceiver, filter)
            }

            observeFlows()
            syncTargets()
            true
        } catch (e: Throwable) {
            CrashLog.append(hostCtx, "tepi.attach", e)
            false
        }
    }

    fun detach() {
        if (!attached) return
        attached = false
        stopAnim()
        main.removeCallbacksAndMessages(null)
        scope.cancel()
        try { hostCtx.unregisterReceiver(screenReceiver) } catch (_: Throwable) { }
        try { wm.removeView(this) } catch (_: Throwable) { }
    }

    fun applyConfig(newCfg: TepiConfig) {
        config = newCfg
        syncTargets()
    }

    private fun observeFlows() {
        scope.launch {
            TepiStateHub.config.collectLatest {
                config = it
                syncTargets()
            }
        }
        scope.launch {
            TepiStateHub.media.collectLatest {
                media = it
                if (it.active && it.playing && mode == TepiCapsuleMode.COLLAPSED && config.showMedia) {
                    activeCard = TepiActiveCard.MEDIA
                }
                syncTargets()
            }
        }
        scope.launch {
            TepiStateHub.alert.collectLatest {
                alert = it
                if (it != null && config.showNotifications) {
                    activeCard = TepiActiveCard.NOTIFICATION
                    if (mode == TepiCapsuleMode.COLLAPSED) mode = TepiCapsuleMode.COMPACT
                }
                syncTargets()
            }
        }
        scope.launch {
            TepiStateHub.systemEvent.collectLatest {
                systemEvent = it
                if (it != null && config.showSystemEvents && mode == TepiCapsuleMode.COLLAPSED && alert == null && assistant == null) {
                    activeCard = TepiActiveCard.SYSTEM
                }
                syncTargets()
            }
        }
        scope.launch {
            TepiStateHub.assistant.collectLatest {
                assistant = it
                if (it != null) {
                    activeCard = TepiActiveCard.ASSISTANT
                    if (it.phase == TepiAssistantPhase.REPLY) {
                        mode = TepiCapsuleMode.EXPANDED
                        armAutoCollapse(7000L)
                    } else if (mode == TepiCapsuleMode.COLLAPSED) {
                        mode = TepiCapsuleMode.COMPACT
                    }
                }
                syncTargets()
            }
        }
        scope.launch {
            TepiStateHub.hiddenUntilMs.collectLatest {
                hiddenUntilMs = it
                syncTargets()
            }
        }
        scope.launch {
            TepiStateHub.pulseToken.collectLatest { token ->
                if (token > 0L && attached && !screenOff) {
                    if (assistant != null) activeCard = TepiActiveCard.ASSISTANT
                    mode = TepiCapsuleMode.EXPANDED
                    syncTargets(TepiTune.OPEN)
                    armAutoCollapse(6500L)
                }
            }
        }
    }

    private fun availableCards(): List<TepiActiveCard> {
        val list = ArrayList<TepiActiveCard>(4)
        if (assistant != null) list.add(TepiActiveCard.ASSISTANT)
        if (alert != null && config.showNotifications) list.add(TepiActiveCard.NOTIFICATION)
        if (media.active && config.showMedia) list.add(TepiActiveCard.MEDIA)
        if (systemEvent != null && config.showSystemEvents) list.add(TepiActiveCard.SYSTEM)
        return list
    }

    private fun hasActiveContent(): Boolean = availableCards().isNotEmpty()

    private fun shouldHide(): Boolean {
        if (screenOff) return true
        if (System.currentTimeMillis() < hiddenUntilMs && alert?.isCall != true) return true
        if (config.hideLandscape && resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE) {
            return true
        }
        return false
    }

    private fun shouldAnimateWave(): Boolean {
        if (screenOff || visibility != VISIBLE) return false
        if (activeCard == TepiActiveCard.ASSISTANT && assistant != null &&
            assistant?.phase != TepiAssistantPhase.REPLY
        ) return true
        return config.showVisualizer && media.active && media.playing &&
            (activeCard == TepiActiveCard.MEDIA || mode == TepiCapsuleMode.COMPACT)
    }

    private fun syncTargets(tune: TepiTune? = null) {
        if (!attached) return
        val hidden = shouldHide()
        val cards = availableCards()
        if (activeCard != TepiActiveCard.QUICK_MENU && activeCard !in cards) {
            activeCard = cards.firstOrNull() ?: TepiActiveCard.MEDIA
        }

        if (hidden) {
            visibility = INVISIBLE
            stopAnim()
            return
        }
        visibility = VISIBLE

        val effectiveMode = when {
            mode == TepiCapsuleMode.EXPANDED -> TepiCapsuleMode.EXPANDED
            cards.isNotEmpty() -> TepiCapsuleMode.COMPACT
            else -> TepiCapsuleMode.COLLAPSED
        }
        mode = effectiveMode

        val screenW = resources.displayMetrics.widthPixels.toFloat()
        val (tw, th, tr, chosenTune) = when (effectiveMode) {
            TepiCapsuleMode.COLLAPSED -> Quad(
                dp(config.idleWidthDp),
                dp(config.idleHeightDp),
                dp(config.idleHeightDp / 2f),
                tune ?: TepiTune.CLOSE,
            )
            TepiCapsuleMode.COMPACT -> Quad(
                min(dp(config.compactWidthDp), screenW - dp(24f)),
                dp(config.compactHeightDp),
                dp(config.compactHeightDp / 2f),
                tune ?: TepiTune.COMPACT,
            )
            TepiCapsuleMode.EXPANDED -> {
                val h = expandedHeightDp()
                Quad(
                    min(dp(config.expandedWidthDp), screenW - dp(20f)),
                    dp(h),
                    dp(config.cornerRadiusDp),
                    tune ?: TepiTune.OPEN,
                )
            }
        }

        sprW.to(tw, chosenTune)
        sprH.to(th, chosenTune)
        sprR.to(tr, chosenTune)
        sprAlpha.to(config.opacity.coerceIn(0.6f, 1f), chosenTune)

        // Ensure window updates immediately if expanded or position changed
        updateWindowSizeIfNeeded(force = true)
        startAnim()
    }

    private fun expandedHeightDp(): Float = when (activeCard) {
        TepiActiveCard.MEDIA -> 152f
        TepiActiveCard.NOTIFICATION -> 128f
        TepiActiveCard.SYSTEM -> 126f
        TepiActiveCard.ASSISTANT -> 136f
        TepiActiveCard.QUICK_MENU -> 148f
    }

    private fun startAnim() {
        if (animating) return
        animating = true
        lastFrameNs = 0L
        Choreographer.getInstance().postFrameCallback(frameCallback)
    }

    private fun stopAnim() {
        if (!animating) return
        animating = false
        lastFrameNs = 0L
        Choreographer.getInstance().removeFrameCallback(frameCallback)
    }

    private fun updateWindowSizeIfNeeded(force: Boolean = false) {
        if (!attached) return
        // Add tiny 4dp halo so strokes/glows never clip
        val pad = dp(4f).toInt()
        val w = (max(sprW.value, sprW.target.takeIf { sprW.value < it } ?: 0f) + pad * 2).toInt()
            .coerceAtLeast(1)
        val h = (max(sprH.value, sprH.target.takeIf { sprH.value < it } ?: 0f) + pad * 2).toInt()
            .coerceAtLeast(1)
        val x = dp(config.offsetXDp).toInt()
        val y = (dp(config.offsetYDp) - pad).toInt()

        val shrunk = abs(w - lastWinW) > pad || abs(h - lastWinH) > pad
        if (force || shrunk || x != lastWinX || y != lastWinY || w > lastWinW || h > lastWinH) {
            lp.width = max(w, (sprW.value + pad * 2).toInt())
            lp.height = max(h, (sprH.value + pad * 2).toInt())
            lp.x = x
            lp.y = y
            lastWinW = lp.width
            lastWinH = lp.height
            lastWinX = x
            lastWinY = y
            try {
                wm.updateViewLayout(this, lp)
            } catch (_: Throwable) { }
        }
    }

    private fun armAutoCollapse(delayMs: Long) {
        main.removeCallbacks(autoCollapse)
        main.postDelayed(autoCollapse, delayMs)
    }

    override fun onDraw(canvas: Canvas) {
        val cw = width.toFloat()
        val drawW = sprW.value.coerceAtLeast(dp(40f))
        val drawH = sprH.value.coerceAtLeast(dp(20f))
        val left = (cw - drawW) / 2f
        val top = dp(4f)
        val right = left + drawW
        val bottom = top + drawH
        val radius = sprR.value.coerceAtMost(drawH / 2f)

        pillRect.set(left, top, right, bottom)
        val alphaInt = (sprAlpha.value.coerceIn(0f, 1f) * 255).toInt()

        // Main capsule background (pure AMOLED black like Dynamic Island / Tepi)
        bgPaint.color = Color.argb(alphaInt, 8, 10, 18)
        canvas.drawRoundRect(pillRect, radius, radius, bgPaint)

        // Subtle ROBIT cyan->purple border glow on active/expanded states
        val borderWidth = if (mode == TepiCapsuleMode.COLLAPSED) dp(0.8f) else dp(1.3f)
        strokePaint.strokeWidth = borderWidth
        if (mode == TepiCapsuleMode.COLLAPSED) {
            strokePaint.shader = null
            strokePaint.color = Color.argb(65, 255, 255, 255)
        } else {
            strokePaint.shader = LinearGradient(
                pillRect.left, pillRect.top, pillRect.right, pillRect.bottom,
                intArrayOf(
                    Color.argb(200, 34, 211, 238), // cyan
                    Color.argb(140, 99, 102, 241), // indigo
                    Color.argb(200, 168, 85, 247), // purple
                ),
                null,
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRoundRect(pillRect, radius, radius, strokePaint)
        strokePaint.shader = null

        // Clip interior content cleanly to rounded capsule
        clipPath.reset()
        clipPath.addRoundRect(pillRect, radius, radius, Path.Direction.CW)
        canvas.save()
        canvas.clipPath(clipPath)

        when (mode) {
            TepiCapsuleMode.COLLAPSED -> drawCollapsed(canvas, pillRect)
            TepiCapsuleMode.COMPACT -> drawCompact(canvas, pillRect)
            TepiCapsuleMode.EXPANDED -> drawExpanded(canvas, pillRect)
        }

        canvas.restore()
    }

    private fun drawCollapsed(canvas: Canvas, r: RectF) {
        if (!config.showIdleEyes) return
        val cy = r.centerY()
        val gap = dp(18f)
        val eyeR = dp(2.1f)
        accentPaint.shader = null
        accentPaint.color = Color.argb(210, 56, 189, 248)
        canvas.drawCircle(r.centerX() - gap / 2f, cy, eyeR, accentPaint)
        accentPaint.color = Color.argb(210, 168, 85, 247)
        canvas.drawCircle(r.centerX() + gap / 2f, cy, eyeR, accentPaint)
    }

    private fun drawCompact(canvas: Canvas, r: RectF) {
        val cy = r.centerY()
        val pad = dp(10f)
        when (activeCard) {
            TepiActiveCard.ASSISTANT -> {
                val a = assistant ?: return
                // Glowing dot left + animated waveform right
                accentPaint.color = a.accentHex
                canvas.drawCircle(r.left + pad + dp(6f), cy, dp(6f), accentPaint)
                titlePaint.textSize = sp(11f)
                titlePaint.color = Color.WHITE
                canvas.drawText(a.title, r.left + pad + dp(18f), cy + dp(4f), titlePaint)
                drawWaveform(canvas, r.right - pad - dp(26f), cy, dp(22f), dp(14f), 4, true)
            }
            TepiActiveCard.NOTIFICATION -> {
                val n = alert ?: return
                accentPaint.color = if (n.isCall) Color.parseColor("#22C55E") else Color.parseColor("#38BDF8")
                canvas.drawCircle(r.left + pad + dp(6f), cy, dp(6f), accentPaint)
                val avail = (r.width() - dp(46f)).coerceAtLeast(dp(40f))
                titlePaint.textSize = sp(11f)
                val label = TextUtils.ellipsize(n.title.ifBlank { n.appLabel }, titlePaint, avail, TextUtils.TruncateAt.END).toString()
                canvas.drawText(label, r.left + pad + dp(18f), cy + dp(4f), titlePaint)
            }
            TepiActiveCard.MEDIA -> {
                // Album art thumbnail on left
                val artSize = dp(20f)
                tempRect.set(r.left + pad, cy - artSize / 2f, r.left + pad + artSize, cy + artSize / 2f)
                val bmp = media.art
                if (bmp != null && !bmp.isRecycled) {
                    val save = canvas.save()
                    val artPath = Path().apply { addRoundRect(tempRect, dp(6f), dp(6f), Path.Direction.CW) }
                    canvas.clipPath(artPath)
                    canvas.drawBitmap(bmp, null, tempRect, iconPaint)
                    canvas.restoreToCount(save)
                } else {
                    accentPaint.color = Color.parseColor("#6366F1")
                    canvas.drawRoundRect(tempRect, dp(6f), dp(6f), accentPaint)
                }
                // Compact waveform on right
                drawWaveform(canvas, r.right - pad - dp(26f), cy, dp(24f), dp(14f), 4, media.playing)
            }
            else -> {
                val sys = systemEvent ?: return
                accentPaint.color = sys.accentHex
                canvas.drawCircle(r.left + pad + dp(6f), cy, dp(5.5f), accentPaint)
                titlePaint.textSize = sp(11f)
                canvas.drawText(sys.value, r.left + pad + dp(17f), cy + dp(4f), titlePaint)
                subPaint.textSize = sp(10.5f)
                val rightTxt = sys.label.take(10)
                val rw = subPaint.measureText(rightTxt)
                canvas.drawText(rightTxt, r.right - pad - rw, cy + dp(4f), subPaint)
            }
        }
    }

    private fun drawExpanded(canvas: Canvas, r: RectF) {
        clearHitboxes()
        when (activeCard) {
            TepiActiveCard.MEDIA -> drawMediaExpanded(canvas, r)
            TepiActiveCard.NOTIFICATION -> drawAlertExpanded(canvas, r)
            TepiActiveCard.ASSISTANT -> drawAssistantExpanded(canvas, r)
            TepiActiveCard.QUICK_MENU -> drawQuickMenuExpanded(canvas, r)
            TepiActiveCard.SYSTEM -> drawSystemExpanded(canvas, r)
        }
    }

    private fun drawMediaExpanded(canvas: Canvas, r: RectF) {
        val pad = dp(16f)
        val artSize = dp(54f)
        tempRect.set(r.left + pad, r.top + pad, r.left + pad + artSize, r.top + pad + artSize)
        val bmp = media.art
        if (bmp != null && !bmp.isRecycled) {
            val save = canvas.save()
            val p = Path().apply { addRoundRect(tempRect, dp(14f), dp(14f), Path.Direction.CW) }
            canvas.clipPath(p)
            canvas.drawBitmap(bmp, null, tempRect, iconPaint)
            canvas.restoreToCount(save)
        } else {
            accentPaint.shader = LinearGradient(
                tempRect.left, tempRect.top, tempRect.right, tempRect.bottom,
                Color.parseColor("#06B6D4"), Color.parseColor("#A855F7"), Shader.TileMode.CLAMP
            )
            canvas.drawRoundRect(tempRect, dp(14f), dp(14f), accentPaint)
            accentPaint.shader = null
        }

        val textX = tempRect.right + dp(12f)
        val textW = (r.right - textX - dp(46f)).coerceAtLeast(dp(40f))
        titlePaint.textSize = sp(14.5f)
        val t = TextUtils.ellipsize(media.title.ifBlank { "Tidak ada media" }, titlePaint, textW, TextUtils.TruncateAt.END).toString()
        canvas.drawText(t, textX, r.top + pad + dp(20f), titlePaint)

        subPaint.textSize = sp(12f)
        val a = TextUtils.ellipsize(media.artist.ifBlank { media.pkg }, subPaint, textW, TextUtils.TruncateAt.END).toString()
        canvas.drawText(a, textX, r.top + pad + dp(38f), subPaint)

        drawWaveform(canvas, r.right - pad - dp(28f), r.top + pad + dp(26f), dp(26f), dp(18f), 5, media.playing)

        // Progress bar
        val barTop = tempRect.bottom + dp(14f)
        val barLeft = r.left + pad
        val barRight = r.right - pad
        val barH = dp(4f)
        barPaint.color = Color.argb(65, 255, 255, 255)
        canvas.drawRoundRect(barLeft, barTop, barRight, barTop + barH, dp(2f), dp(2f), barPaint)
        val dur = media.durationMs
        val pos = if (media.playing) TepiMediaMonitor.positionMs() else media.positionMs
        val frac = if (dur > 0L) (pos.toFloat() / dur.toFloat()).coerceIn(0f, 1f) else 0f
        barPaint.shader = LinearGradient(
            barLeft, barTop, barRight, barTop,
            Color.parseColor("#22D3EE"), Color.parseColor("#A855F7"), Shader.TileMode.CLAMP
        )
        canvas.drawRoundRect(barLeft, barTop, barLeft + (barRight - barLeft) * frac, barTop + barH, dp(2f), dp(2f), barPaint)
        barPaint.shader = null

        // Playback controls row
        val btnY = barTop + dp(28f)
        val btnH = dp(34f)
        val cx = r.centerX()
        hitPrev.set(cx - dp(96f), btnY - btnH / 2f, cx - dp(40f), btnY + btnH / 2f)
        hitPlay.set(cx - dp(30f), btnY - btnH / 2f, cx + dp(30f), btnY + btnH / 2f)
        hitNext.set(cx + dp(40f), btnY - btnH / 2f, cx + dp(96f), btnY + btnH / 2f)

        drawPillButton(canvas, hitPrev, "◀◀", Color.argb(40, 255, 255, 255))
        drawPillButton(
            canvas, hitPlay, if (media.playing) "❚❚" else "▶",
            Color.argb(220, 56, 189, 248)
        )
        drawPillButton(canvas, hitNext, "▶▶", Color.argb(40, 255, 255, 255))
    }

    private fun drawAlertExpanded(canvas: Canvas, r: RectF) {
        val n = alert ?: return
        val pad = dp(16f)
        accentPaint.color = if (n.isCall) Color.parseColor("#22C55E") else if (n.isTimer) Color.parseColor("#F59E0B") else Color.parseColor("#38BDF8")
        canvas.drawCircle(r.left + pad + dp(10f), r.top + pad + dp(12f), dp(10f), accentPaint)

        val tx = r.left + pad + dp(28f)
        val tw = (r.right - tx - pad).coerceAtLeast(dp(60f))
        titlePaint.textSize = sp(14f)
        val title = TextUtils.ellipsize(n.title.ifBlank { n.appLabel }, titlePaint, tw, TextUtils.TruncateAt.END).toString()
        canvas.drawText(title, tx, r.top + pad + dp(16f), titlePaint)

        subPaint.textSize = sp(11.5f)
        val meta = TextUtils.ellipsize(n.appLabel, subPaint, tw, TextUtils.TruncateAt.END).toString()
        canvas.drawText(meta, tx, r.top + pad + dp(32f), subPaint)

        subPaint.textSize = sp(12.5f)
        val body = TextUtils.ellipsize(n.text, subPaint, r.width() - pad * 2, TextUtils.TruncateAt.END).toString()
        canvas.drawText(body, r.left + pad, r.top + pad + dp(58f), subPaint)

        val btnTop = r.bottom - dp(44f)
        val btnBot = r.bottom - dp(12f)
        hitAction1.set(r.left + pad, btnTop, r.centerX() - dp(6f), btnBot)
        hitDismiss.set(r.centerX() + dp(6f), btnTop, r.right - pad, btnBot)
        drawPillButton(canvas, hitAction1, if (n.isCall) "Buka Panggilan" else "Buka", Color.argb(210, 37, 99, 235))
        drawPillButton(canvas, hitDismiss, "Tutup", Color.argb(45, 255, 255, 255))
    }

    private fun drawAssistantExpanded(canvas: Canvas, r: RectF) {
        val a = assistant ?: return
        val pad = dp(16f)
        accentPaint.shader = LinearGradient(
            r.left, r.top, r.left + dp(32f), r.top + dp(32f),
            Color.parseColor("#22D3EE"), Color.parseColor("#A855F7"), Shader.TileMode.CLAMP
        )
        canvas.drawCircle(r.left + pad + dp(12f), r.top + pad + dp(14f), dp(12f), accentPaint)
        accentPaint.shader = null

        titlePaint.textSize = sp(14f)
        canvas.drawText(a.title, r.left + pad + dp(32f), r.top + pad + dp(18f), titlePaint)
        drawWaveform(canvas, r.right - pad - dp(34f), r.top + pad + dp(14f), dp(30f), dp(18f), 5, a.phase != TepiAssistantPhase.REPLY)

        subPaint.textSize = sp(13f)
        val msg = TextUtils.ellipsize(a.message.ifBlank { "Asisten ROBIT siap membantu." }, subPaint, r.width() - pad * 2, TextUtils.TruncateAt.END).toString()
        canvas.drawText(msg, r.left + pad, r.top + pad + dp(56f), subPaint)

        val btnTop = r.bottom - dp(44f)
        val btnBot = r.bottom - dp(12f)
        hitDismiss.set(r.left + pad, btnTop, r.right - pad, btnBot)
        drawPillButton(canvas, hitDismiss, "Selesai", Color.argb(55, 255, 255, 255))
    }

    private fun drawSystemExpanded(canvas: Canvas, r: RectF) {
        val s = systemEvent ?: return
        val pad = dp(16f)
        accentPaint.color = s.accentHex
        canvas.drawCircle(r.left + pad + dp(8f), r.top + pad + dp(14f), dp(8f), accentPaint)
        titlePaint.textSize = sp(15f)
        canvas.drawText("${s.label} • ${s.value}", r.left + pad + dp(24f), r.top + pad + dp(19f), titlePaint)
        if (s.detail.isNotBlank()) {
            subPaint.textSize = sp(12.5f)
            val d = TextUtils.ellipsize(s.detail, subPaint, r.width() - pad * 2, TextUtils.TruncateAt.END).toString()
            canvas.drawText(d, r.left + pad, r.top + pad + dp(46f), subPaint)
        }
        val btnTop = r.bottom - dp(44f)
        val btnBot = r.bottom - dp(12f)
        hitAction1.set(r.left + pad, btnTop, r.centerX() - dp(6f), btnBot)
        hitDismiss.set(r.centerX() + dp(6f), btnTop, r.right - pad, btnBot)
        drawPillButton(canvas, hitAction1, "Buka ROBIT", Color.argb(200, 14, 116, 144))
        drawPillButton(canvas, hitDismiss, "Sembunyi", Color.argb(45, 255, 255, 255))
    }

    private fun drawQuickMenuExpanded(canvas: Canvas, r: RectF) {
        val pad = dp(14f)
        titlePaint.textSize = sp(13.5f)
        canvas.drawText("Aksi Cepat ROBIT", r.left + pad, r.top + pad + dp(14f), titlePaint)

        val gap = dp(8f)
        val btnW = (r.width() - pad * 2 - gap) / 2f
        val btnH = dp(38f)
        val row1Y = r.top + pad + dp(28f)
        val row2Y = row1Y + btnH + gap

        hitAction1.set(r.left + pad, row1Y, r.left + pad + btnW, row1Y + btnH)
        hitAction2.set(hitAction1.right + gap, row1Y, r.right - pad, row1Y + btnH)
        hitAction3.set(r.left + pad, row2Y, r.left + pad + btnW, row2Y + btnH)
        hitAction4.set(hitAction3.right + gap, row2Y, r.right - pad, row2Y + btnH)

        drawPillButton(canvas, hitAction1, if (config.quickTranslate) "Terjemah Cepat" else "Asisten ROBIT", Color.argb(200, 6, 182, 212))
        drawPillButton(canvas, hitAction2, "Sembunyi 1 jam", Color.argb(55, 255, 255, 255))
        drawPillButton(canvas, hitAction3, "Mode Bank", Color.argb(180, 217, 119, 6))
        drawPillButton(canvas, hitAction4, "Pengaturan", Color.argb(190, 99, 102, 241))
    }

    private fun drawPillButton(canvas: Canvas, rect: RectF, label: String, color: Int) {
        bgPaint.color = color
        canvas.drawRoundRect(rect, rect.height() / 2f, rect.height() / 2f, bgPaint)
        btnPaint.textSize = sp(12f)
        val fm = btnPaint.fontMetrics
        val baseline = rect.centerY() - (fm.ascent + fm.descent) / 2f
        canvas.drawText(label, rect.centerX(), baseline, btnPaint)
    }

    private fun drawWaveform(canvas: Canvas, startX: Float, cy: Float, totalW: Float, maxH: Float, count: Int, active: Boolean) {
        val gap = dp(2.2f)
        val barW = ((totalW - gap * (count - 1)) / count).coerceAtLeast(dp(2f))
        barPaint.shader = LinearGradient(
            startX, cy - maxH / 2f, startX + totalW, cy + maxH / 2f,
            Color.parseColor("#22D3EE"), Color.parseColor("#A855F7"), Shader.TileMode.CLAMP
        )
        for (i in 0 until count) {
            val h = if (active) {
                val wave = 0.35f + 0.65f * abs(sin(animPhase + i * 0.9f))
                (maxH * wave).coerceAtLeast(dp(3.5f))
            } else {
                dp(3.5f)
            }
            val x = startX + i * (barW + gap)
            canvas.drawRoundRect(x, cy - h / 2f, x + barW, cy + h / 2f, barW / 2f, barW / 2f, barPaint)
        }
        barPaint.shader = null
    }

    private fun clearHitboxes() {
        hitPrev.setEmpty(); hitPlay.setEmpty(); hitNext.setEmpty()
        hitDismiss.setEmpty(); hitAction1.setEmpty(); hitAction2.setEmpty()
        hitAction3.setEmpty(); hitAction4.setEmpty()
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_OUTSIDE -> {
                if (mode == TepiCapsuleMode.EXPANDED) {
                    collapse()
                }
                return false
            }
            MotionEvent.ACTION_DOWN -> {
                downX = event.x
                downY = event.y
                downTime = SystemClock.uptimeMillis()
                dragging = false
                longPressed = false
                main.removeCallbacks(longPressTask)
                main.postDelayed(longPressTask, longPressTimeout)
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                val dx = event.x - downX
                val dy = event.y - downY
                if (abs(dx) > touchSlop || abs(dy) > touchSlop) {
                    dragging = true
                    main.removeCallbacks(longPressTask)
                }
                return true
            }
            MotionEvent.ACTION_UP -> {
                main.removeCallbacks(longPressTask)
                if (longPressed) return true
                val dx = event.x - downX
                val dy = event.y - downY
                val elapsed = SystemClock.uptimeMillis() - downTime

                // Swipe gestures
                if (dragging) {
                    if (abs(dx) > abs(dy) && abs(dx) > dp(28f)) {
                        cycleCard(if (dx < 0f) 1 else -1)
                        return true
                    } else if (dy < -dp(24f)) {
                        if (mode == TepiCapsuleMode.EXPANDED) {
                            collapse()
                        } else if (activeCard == TepiActiveCard.NOTIFICATION) {
                            TepiStateHub.clearAlert()
                        } else if (activeCard == TepiActiveCard.ASSISTANT) {
                            RobitAssistantHook.dismiss()
                        }
                        return true
                    }
                }

                // Single tap
                if (elapsed < 450L) {
                    handleTap(event.x, event.y)
                }
                return true
            }
            MotionEvent.ACTION_CANCEL -> {
                main.removeCallbacks(longPressTask)
                return false
            }
        }
        return super.onTouchEvent(event)
    }

    private fun handleTap(x: Float, y: Float) {
        performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        if (mode != TepiCapsuleMode.EXPANDED) {
            if (!hasActiveContent()) {
                activeCard = TepiActiveCard.QUICK_MENU
            }
            mode = TepiCapsuleMode.EXPANDED
            syncTargets(TepiTune.OPEN)
            armAutoCollapse(8000L)
            return
        }

        // Expanded hitboxes
        when (activeCard) {
            TepiActiveCard.MEDIA -> when {
                hitPrev.contains(x, y) -> { TepiMediaMonitor.prev(); armAutoCollapse(8000L) }
                hitPlay.contains(x, y) -> { TepiMediaMonitor.toggle(); armAutoCollapse(8000L) }
                hitNext.contains(x, y) -> { TepiMediaMonitor.next(); armAutoCollapse(8000L) }
                else -> { TepiMediaMonitor.openPlayerApp(hostCtx); collapse() }
            }
            TepiActiveCard.NOTIFICATION -> when {
                hitDismiss.contains(x, y) -> { TepiStateHub.clearAlert(); collapse() }
                hitAction1.contains(x, y) -> {
                    try { alert?.contentIntent?.send() } catch (_: Throwable) { }
                    TepiStateHub.clearAlert()
                    collapse()
                }
                else -> collapse()
            }
            TepiActiveCard.ASSISTANT -> {
                if (hitDismiss.contains(x, y)) {
                    RobitAssistantHook.dismiss()
                }
                collapse()
            }
            TepiActiveCard.SYSTEM -> when {
                hitDismiss.contains(x, y) -> { TepiStateHub.clearSystemEvent(); collapse() }
                hitAction1.contains(x, y) -> { openRobitApp(); collapse() }
                else -> collapse()
            }
            TepiActiveCard.QUICK_MENU -> when {
                hitAction1.contains(x, y) -> {
                    if (config.quickTranslate) triggerQuickTranslate()
                    else RobitAssistantHook.showListening("Asisten ROBIT siap membantu!")
                    collapse()
                }
                hitAction2.contains(x, y) -> {
                    TepiStateHub.hideTemporarily(60 * 60_000L)
                    collapse()
                }
                hitAction3.contains(x, y) -> {
                    TepiAccessibilityService.instance?.stepAside(null)
                    collapse()
                }
                hitAction4.contains(x, y) -> {
                    openRobitApp()
                    collapse()
                }
                else -> collapse()
            }
        }
    }

    private fun cycleCard(step: Int) {
        val cards = availableCards()
        if (cards.isEmpty()) return
        val idx = cards.indexOf(activeCard).coerceAtLeast(0)
        val next = (idx + step + cards.size) % cards.size
        activeCard = cards[next]
        performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        syncTargets(TepiTune.SNAPPY)
        if (mode == TepiCapsuleMode.EXPANDED) armAutoCollapse(8000L)
    }

    private fun collapse() {
        main.removeCallbacks(autoCollapse)
        mode = if (hasActiveContent()) TepiCapsuleMode.COMPACT else TepiCapsuleMode.COLLAPSED
        if (activeCard == TepiActiveCard.QUICK_MENU) {
            activeCard = availableCards().firstOrNull() ?: TepiActiveCard.MEDIA
        }
        syncTargets(TepiTune.CLOSE)
    }

    private fun openRobitApp() {
        try {
            val intent = Intent(hostCtx, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            hostCtx.startActivity(intent)
        } catch (_: Throwable) { }
    }

    private fun triggerQuickTranslate() {
        try {
            val cm = hostCtx.getSystemService(ClipboardManager::class.java)
            val text = cm?.primaryClip?.getItemAt(0)?.coerceToText(hostCtx)?.toString()?.trim().orEmpty()
            val intent = if (text.isNotBlank()) {
                Intent(Intent.ACTION_TRANSLATE).apply {
                    putExtra(Intent.EXTRA_TEXT, text)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            } else {
                Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, "")
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            }
            if (text.isNotBlank()) {
                hostCtx.startActivity(intent)
            } else {
                RobitAssistantHook.showReply("Terjemah Cepat", "Salin teks dulu untuk diterjemahkan.")
            }
        } catch (_: Throwable) {
            RobitAssistantHook.showReply("Terjemah Cepat", "Tidak ada aplikasi penerjemah yang mendukung.")
        }
    }

    private fun dp(v: Float): Float = v * density
    private fun sp(v: Float): Float = v * resources.displayMetrics.scaledDensity

    private data class Quad<A, B, C, D>(val a: A, val b: B, val c: C, val d: D)
}
