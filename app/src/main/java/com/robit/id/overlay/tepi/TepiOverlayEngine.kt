/*
 * Adapted from Tepi untuk Android (https://github.com/odlaver/tepi-android)
 * Copyright (c) 2026 R. Revaldo Vabiansyah (odlaver)
 * Licensed under the MIT License.
 */
package com.robit.id.overlay.tepi

import android.annotation.SuppressLint
import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.ClipData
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
import android.view.WindowInsets
import android.view.WindowManager
import android.widget.Toast
import com.robit.id.CrashLog
import com.robit.id.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Hardware-accelerated Dynamic Island overlay view styled after Tepi v2.6.1:
 * - Materials: Solid Black, Liquid Glass (Kaca Cair), Frosted Glass (Kaca Buram)
 * - Themes: Dark, Light, Follow System
 * - Orientation (portrait/landscape/tablet/foldable) & fullscreen auto-hide
 * - Live preview sync from Settings
 * - Cards: Media (+ synced 2-line lyrics & visualizer), Notification (+ OTP copy),
 *   Shelf (Rak file transfer progress + Batal/Ulangi), System, ROBIT Assistant, Quick Menu
 */
@SuppressLint("ViewConstructor")
class TepiOverlayEngine(
    private val hostCtx: Context,
    private val windowType: Int,
) : View(hostCtx) {

    private val wm = hostCtx.getSystemService(WindowManager::class.java)
    private val keyguard = hostCtx.getSystemService(KeyguardManager::class.java)
    private val main = Handler(Looper.getMainLooper())
    private val density = resources.displayMetrics.density
    private val touchSlop = ViewConfiguration.get(hostCtx).scaledTouchSlop
    private val longPressTimeout = ViewConfiguration.getLongPressTimeout().toLong()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private var config = TepiStateHub.config.value
    private var media = TepiStateHub.media.value
    private var lyrics = TepiStateHub.lyrics.value
    private var alert = TepiStateHub.alert.value
    private var systemEvent = TepiStateHub.systemEvent.value
    private var assistant = TepiStateHub.assistant.value
    private var shelf = TepiStateHub.shelf.value
    private var hiddenUntilMs = TepiStateHub.hiddenUntilMs.value
    private var previewOverride: TepiCapsuleMode? = TepiStateHub.previewMode.value

    private var mode = TepiCapsuleMode.COLLAPSED
    private var activeCard = TepiActiveCard.MEDIA
    private var attached = false
    private var screenOff = false
    private var fullscreen = false

    private val sprW = TepiSpring(dp(86f), 0.3f)
    private val sprH = TepiSpring(dp(26f), 0.3f)
    private val sprR = TepiSpring(dp(13f), 0.25f)
    private val sprAlpha = TepiSpring(1f, 0.01f)
    private val sprOpen = TepiSpring(0f, 0.005f)

    private var animating = false
    private var lastFrameNs = 0L
    private var animPhase = 0f

    private val pillRect = RectF()
    private val innerRect = RectF()
    private val clipPath = Path()
    private val tempRect = RectF()

    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val sheenPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val sweepPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val lipPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val accentPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val iconPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val barPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }
    private val subPaint = TextPaint(Paint.ANTI_ALIAS_FLAG)
    private val btnPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }

    private val hitPrev = RectF()
    private val hitPlay = RectF()
    private val hitNext = RectF()
    private val hitDismiss = RectF()
    private val hitAction1 = RectF()
    private val hitAction2 = RectF()
    private val hitAction3 = RectF()
    private val hitAction4 = RectF()
    private val hitShelfBtn = ArrayList<Pair<RectF, Pair<String, String>>>() // rect to (id, "cancel"|"retry")

    private var downX = 0f
    private var downY = 0f
    private var downTime = 0L
    private var dragging = false
    private var longPressed = false

    private val autoCollapse = Runnable {
        if (previewOverride == null && mode == TepiCapsuleMode.EXPANDED) {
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

            val mw = sprW.step(dt)
            val mh = sprH.step(dt)
            val mr = sprR.step(dt)
            val ma = sprAlpha.step(dt)
            val mo = sprOpen.step(dt)

            val needWave = shouldAnimateWave()
            if (needWave) animPhase += dt * 4.8f

            updateWindowSizeIfNeeded()
            invalidate()

            if (mw || mh || mr || ma || mo || needWave) {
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
            if (screenOff) stopAnim() else syncTargets()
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

            setOnApplyWindowInsetsListener { _, insets ->
                if (Build.VERSION.SDK_INT >= 30) {
                    val statusVisible = insets.isVisible(WindowInsets.Type.statusBars())
                    val isFull = !statusVisible && previewOverride == null
                    if (isFull != fullscreen) {
                        fullscreen = isFull
                        syncTargets()
                    }
                }
                insets
            }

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

    override fun onConfigurationChanged(newConfig: Configuration?) {
        super.onConfigurationChanged(newConfig)
        syncTargets()
    }

    private fun observeFlows() {
        scope.launch { TepiStateHub.config.collectLatest { config = it; syncTargets() } }
        scope.launch {
            TepiStateHub.media.collectLatest {
                media = it
                if (it.active && it.playing && mode == TepiCapsuleMode.COLLAPSED && config.showMedia) {
                    activeCard = TepiActiveCard.MEDIA
                }
                syncTargets()
            }
        }
        scope.launch { TepiStateHub.lyrics.collectLatest { lyrics = it; if (mode == TepiCapsuleMode.EXPANDED && activeCard == TepiActiveCard.MEDIA) invalidate() } }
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
            TepiStateHub.shelf.collectLatest {
                shelf = it
                if (it.any { item -> item.status == TepiTransferStatus.TRANSFERRING } && config.shelfEnabled) {
                    activeCard = TepiActiveCard.SHELF
                    if (mode == TepiCapsuleMode.COLLAPSED) mode = TepiCapsuleMode.COMPACT
                }
                syncTargets()
            }
        }
        scope.launch { TepiStateHub.hiddenUntilMs.collectLatest { hiddenUntilMs = it; syncTargets() } }
        scope.launch {
            TepiStateHub.previewMode.collectLatest { pv ->
                previewOverride = pv
                if (pv != null) {
                    mode = pv
                    if (pv == TepiCapsuleMode.EXPANDED && !hasActiveContent()) {
                        activeCard = TepiActiveCard.QUICK_MENU
                    }
                }
                syncTargets(TepiTune.OPEN)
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

    private fun isDark(): Boolean = when (config.theme) {
        "light" -> false
        "dark" -> true
        else -> (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
    }

    private fun isLandscape(): Boolean =
        resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE

    private fun availableCards(): List<TepiActiveCard> {
        val list = ArrayList<TepiActiveCard>(5)
        if (assistant != null) list.add(TepiActiveCard.ASSISTANT)
        if (alert != null && config.showNotifications) list.add(TepiActiveCard.NOTIFICATION)
        if (media.active && config.showMedia) list.add(TepiActiveCard.MEDIA)
        if (shelf.isNotEmpty() && config.shelfEnabled) list.add(TepiActiveCard.SHELF)
        if (systemEvent != null && config.showSystemEvents) list.add(TepiActiveCard.SYSTEM)
        return list
    }

    private fun hasActiveContent(): Boolean = availableCards().isNotEmpty()

    private fun evaluateHideReason(): TepiHideReason {
        if (previewOverride != null) return TepiHideReason.NONE
        if (System.currentTimeMillis() < hiddenUntilMs && alert?.isCall != true) return TepiHideReason.HOUR
        if (config.hideFullscreen && fullscreen && alert?.isCall != true) return TepiHideReason.FULLSCREEN
        if (config.hideLandscape && isLandscape() && alert?.isCall != true) return TepiHideReason.LANDSCAPE
        if (!config.alwaysVisible && !hasActiveContent() && mode == TepiCapsuleMode.COLLAPSED) return TepiHideReason.NOT_ALWAYS_VISIBLE
        return TepiHideReason.NONE
    }

    private fun shouldAnimateWave(): Boolean {
        if (screenOff || visibility != VISIBLE) return false
        if (activeCard == TepiActiveCard.ASSISTANT && assistant != null && assistant?.phase != TepiAssistantPhase.REPLY) return true
        return config.showVisualizer && media.active && media.playing &&
            (activeCard == TepiActiveCard.MEDIA || mode == TepiCapsuleMode.COMPACT)
    }

    private fun syncTargets(tune: TepiTune? = null) {
        if (!attached) return
        val reason = evaluateHideReason()
        TepiStateHub.reportHideReason(reason, fullscreen, isLandscape())

        if (screenOff || reason != TepiHideReason.NONE) {
            visibility = INVISIBLE
            stopAnim()
            return
        }
        visibility = VISIBLE

        val cards = availableCards()
        if (activeCard != TepiActiveCard.QUICK_MENU && activeCard !in cards) {
            activeCard = cards.firstOrNull() ?: TepiActiveCard.MEDIA
        }

        val effectiveMode = previewOverride ?: when {
            mode == TepiCapsuleMode.EXPANDED -> TepiCapsuleMode.EXPANDED
            cards.isNotEmpty() -> TepiCapsuleMode.COMPACT
            else -> TepiCapsuleMode.COLLAPSED
        }
        mode = effectiveMode

        val screenW = resources.displayMetrics.widthPixels.toFloat()
        val (tw, th, tr, openTarget, chosenTune) = when (effectiveMode) {
            TepiCapsuleMode.COLLAPSED -> Quint(dp(config.idleWidthDp), dp(config.idleHeightDp), dp(config.idleHeightDp / 2f), 0f, tune ?: TepiTune.CLOSE)
            TepiCapsuleMode.COMPACT -> Quint(min(dp(config.compactWidthDp), screenW - dp(24f)), dp(config.compactHeightDp), dp(config.compactHeightDp / 2f), 0.2f, tune ?: TepiTune.COMPACT)
            TepiCapsuleMode.EXPANDED -> Quint(min(dp(config.expandedWidthDp), screenW - dp(20f)), dp(expandedHeightDp()), dp(config.cornerRadiusDp), 1f, tune ?: TepiTune.OPEN)
        }

        sprW.to(tw, chosenTune)
        sprH.to(th, chosenTune)
        sprR.to(tr, chosenTune)
        sprOpen.to(openTarget, chosenTune)
        sprAlpha.to(config.opacity.coerceIn(0.6f, 1f), chosenTune)

        updateWindowSizeIfNeeded(force = true)
        startAnim()
    }

    private fun expandedHeightDp(): Float = when (activeCard) {
        TepiActiveCard.MEDIA -> if (lyrics.currentLine.isNotBlank()) 192f else 156f
        TepiActiveCard.NOTIFICATION -> if (alert?.otpCode != null && keyguard?.isKeyguardLocked != true) 146f else 128f
        TepiActiveCard.SHELF -> 168f
        TepiActiveCard.SYSTEM -> 126f
        TepiActiveCard.ASSISTANT -> 136f
        TepiActiveCard.QUICK_MENU -> 150f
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
        val pad = dp(5f).toInt()
        val w = (max(sprW.value, sprW.target.takeIf { sprW.value < it } ?: 0f) + pad * 2).toInt().coerceAtLeast(1)
        val h = (max(sprH.value, sprH.target.takeIf { sprH.value < it } ?: 0f) + pad * 2).toInt().coerceAtLeast(1)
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
            try { wm.updateViewLayout(this, lp) } catch (_: Throwable) { }
        }
    }

    private fun armAutoCollapse(delayMs: Long) {
        main.removeCallbacks(autoCollapse)
        main.postDelayed(autoCollapse, delayMs)
    }

    private fun accentStart(): Int = when (config.accentMode) {
        "album" -> if (media.active) media.accentColor else Color.parseColor("#22D3EE")
        "mono" -> if (isDark()) Color.WHITE else Color.parseColor("#0F172A")
        else -> Color.parseColor("#22D3EE")
    }

    private fun accentEnd(): Int = when (config.accentMode) {
        "album" -> if (media.active) media.accentColor else Color.parseColor("#A855F7")
        "mono" -> if (isDark()) Color.parseColor("#CBD5E1") else Color.parseColor("#334155")
        else -> Color.parseColor("#A855F7")
    }

    override fun onDraw(canvas: Canvas) {
        val dark = isDark()
        val material = config.material // "solid" | "liquid" | "frost"
        val liquid = material == "liquid"
        val frost = material == "frost"
        val open = sprOpen.value.coerceIn(0f, 1f)

        val cw = width.toFloat()
        val drawW = sprW.value.coerceAtLeast(dp(40f))
        val drawH = sprH.value.coerceAtLeast(dp(20f))
        val left = (cw - drawW) / 2f
        val top = dp(5f)
        val right = left + drawW
        val bottom = top + drawH
        val radius = sprR.value.coerceAtMost(drawH / 2f)

        pillRect.set(left, top, right, bottom)
        val baseAlpha = (sprAlpha.value.coerceIn(0.6f, 1f) * when {
            liquid -> 212 + (28 * open).toInt()
            frost -> 196 + (34 * open).toInt()
            else -> 255
        }).toInt().coerceIn(0, 255)

        val baseTop = if (dark) {
            when {
                liquid -> Color.argb(baseAlpha, 18, 24, 42)
                frost -> Color.argb(baseAlpha, 26, 32, 48)
                else -> Color.argb(baseAlpha, 6, 8, 14)
            }
        } else {
            when {
                liquid -> Color.argb(baseAlpha, 248, 250, 255)
                frost -> Color.argb(baseAlpha, 238, 242, 248)
                else -> Color.argb(baseAlpha, 255, 255, 255)
            }
        }
        val baseBot = if (dark) {
            when {
                liquid -> Color.argb(baseAlpha, 8, 10, 20)
                frost -> Color.argb(baseAlpha, 14, 18, 30)
                else -> Color.argb(baseAlpha, 6, 8, 14)
            }
        } else {
            when {
                liquid -> Color.argb(baseAlpha, 224, 232, 246)
                frost -> Color.argb(baseAlpha, 226, 232, 240)
                else -> Color.argb(baseAlpha, 248, 250, 252)
            }
        }

        // 1. Body fill
        bgPaint.shader = if (liquid || frost) LinearGradient(0f, top, 0f, bottom, baseTop, baseBot, Shader.TileMode.CLAMP) else null
        bgPaint.color = baseTop
        canvas.drawRoundRect(pillRect, radius, radius, bgPaint)
        bgPaint.shader = null

        // Clip interior for glass sheen, shimmer, and content
        clipPath.reset()
        clipPath.addRoundRect(pillRect, radius, radius, Path.Direction.CW)
        canvas.save()
        canvas.clipPath(clipPath)

        // 2. Liquid Glass specular top sheen & transition sweep
        if (liquid) {
            val sheenH = min(drawH * 0.45f, dp(52f))
            val hiA = if (dark) 56 else 155
            sheenPaint.shader = LinearGradient(0f, top, 0f, top + sheenH, Color.argb(hiA, 255, 255, 255), Color.TRANSPARENT, Shader.TileMode.CLAMP)
            canvas.drawRect(left, top, right, top + sheenH, sheenPaint)

            if (open in 0.03f..0.97f) {
                val band = drawW * 0.45f
                val sx = left - band + (drawW + band) * open
                val sa = (sin(PI * open) * if (dark) 48 else 95).toInt().coerceIn(0, 255)
                sweepPaint.shader = LinearGradient(sx, top, sx + band, bottom, intArrayOf(Color.TRANSPARENT, Color.argb(sa, 255, 255, 255), Color.TRANSPARENT), null, Shader.TileMode.CLAMP)
                canvas.drawRect(left, top, right, bottom, sweepPaint)
            }
        }

        // Text colors adapt to Dark / Light theme
        titlePaint.color = if (dark) Color.WHITE else Color.parseColor("#0F172A")
        subPaint.color = if (dark) Color.argb(195, 226, 232, 240) else Color.argb(190, 51, 65, 85)

        when (mode) {
            TepiCapsuleMode.COLLAPSED -> drawCollapsed(canvas, pillRect)
            TepiCapsuleMode.COMPACT -> drawCompact(canvas, pillRect)
            TepiCapsuleMode.EXPANDED -> drawExpanded(canvas, pillRect, dark)
        }

        canvas.restore()

        // 3. Outer rim & inner glass lip
        val rimW = if (mode == TepiCapsuleMode.COLLAPSED) dp(0.9f) else dp(1.35f)
        rimPaint.strokeWidth = rimW
        if (liquid && mode != TepiCapsuleMode.COLLAPSED) {
            rimPaint.shader = LinearGradient(left, top, right, bottom, intArrayOf(accentStart(), Color.argb(if (dark) 40 else 30, 255, 255, 255), accentEnd()), floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP)
        } else if (frost) {
            rimPaint.shader = null
            rimPaint.color = if (dark) Color.argb(95, 255, 255, 255) else Color.argb(55, 15, 23, 42)
        } else if (mode != TepiCapsuleMode.COLLAPSED) {
            rimPaint.shader = LinearGradient(left, top, right, bottom, accentStart(), accentEnd(), Shader.TileMode.CLAMP)
        } else {
            rimPaint.shader = null
            rimPaint.color = if (dark) Color.argb(65, 255, 255, 255) else Color.argb(45, 15, 23, 42)
        }
        canvas.drawRoundRect(pillRect, radius, radius, rimPaint)
        rimPaint.shader = null

        if (liquid || frost) {
            val inset = dp(1.2f)
            innerRect.set(left + inset, top + inset, right - inset, bottom - inset)
            lipPaint.strokeWidth = dp(0.6f)
            lipPaint.color = if (dark) Color.argb(38, 255, 255, 255) else Color.argb(90, 255, 255, 255)
            canvas.drawRoundRect(innerRect, (radius - inset).coerceAtLeast(1f), (radius - inset).coerceAtLeast(1f), lipPaint)
        }
    }

    private fun drawCollapsed(canvas: Canvas, r: RectF) {
        if (!config.showIdleEyes) return
        val cy = r.centerY()
        val gap = dp(18f)
        val eyeR = dp(2.1f)
        accentPaint.shader = null
        accentPaint.color = accentStart()
        canvas.drawCircle(r.centerX() - gap / 2f, cy, eyeR, accentPaint)
        accentPaint.color = accentEnd()
        canvas.drawCircle(r.centerX() + gap / 2f, cy, eyeR, accentPaint)
    }

    private fun drawCompact(canvas: Canvas, r: RectF) {
        val cy = r.centerY()
        val pad = dp(10f)
        when (activeCard) {
            TepiActiveCard.ASSISTANT -> {
                val a = assistant ?: return
                accentPaint.color = a.accentHex
                canvas.drawCircle(r.left + pad + dp(6f), cy, dp(6f), accentPaint)
                titlePaint.textSize = dp(11f)
                canvas.drawText(a.title, r.left + pad + dp(18f), cy + dp(4f), titlePaint)
                drawWaveform(canvas, r.right - pad - dp(26f), cy, dp(22f), dp(14f), 4, true)
            }
            TepiActiveCard.NOTIFICATION -> {
                val n = alert ?: return
                accentPaint.color = if (n.isCall) Color.parseColor("#22C55E") else if (n.otpCode != null) Color.parseColor("#F59E0B") else accentStart()
                canvas.drawCircle(r.left + pad + dp(6f), cy, dp(6f), accentPaint)
                val avail = (r.width() - dp(46f)).coerceAtLeast(dp(40f))
                titlePaint.textSize = dp(11f)
                val labelTxt = if (n.otpCode != null && keyguard?.isKeyguardLocked != true) "OTP: ${n.otpCode}" else n.title.ifBlank { n.appLabel }
                val label = TextUtils.ellipsize(labelTxt, titlePaint, avail, TextUtils.TruncateAt.END).toString()
                canvas.drawText(label, r.left + pad + dp(18f), cy + dp(4f), titlePaint)
            }
            TepiActiveCard.SHELF -> {
                val topItem = shelf.firstOrNull() ?: return
                accentPaint.color = accentStart()
                canvas.drawCircle(r.left + pad + dp(6f), cy, dp(6f), accentPaint)
                titlePaint.textSize = dp(11f)
                val label = TextUtils.ellipsize("Rak • ${topItem.progress}%", titlePaint, r.width() - dp(50f), TextUtils.TruncateAt.END).toString()
                canvas.drawText(label, r.left + pad + dp(18f), cy + dp(4f), titlePaint)
            }
            TepiActiveCard.MEDIA -> {
                val artSize = dp(20f)
                tempRect.set(r.left + pad, cy - artSize / 2f, r.left + pad + artSize, cy + artSize / 2f)
                val bmp = media.art
                if (bmp != null && !bmp.isRecycled) {
                    val save = canvas.save()
                    canvas.clipPath(Path().apply { addRoundRect(tempRect, dp(6f), dp(6f), Path.Direction.CW) })
                    canvas.drawBitmap(bmp, null, tempRect, iconPaint)
                    canvas.restoreToCount(save)
                } else {
                    accentPaint.color = accentStart()
                    canvas.drawRoundRect(tempRect, dp(6f), dp(6f), accentPaint)
                }
                drawWaveform(canvas, r.right - pad - dp(26f), cy, dp(24f), dp(14f), 4, media.playing)
            }
            else -> {
                val sys = systemEvent ?: return
                accentPaint.color = sys.accentHex
                canvas.drawCircle(r.left + pad + dp(6f), cy, dp(5.5f), accentPaint)
                titlePaint.textSize = dp(11f)
                canvas.drawText(sys.value, r.left + pad + dp(17f), cy + dp(4f), titlePaint)
                subPaint.textSize = dp(10.5f)
                val rightTxt = sys.label.take(10)
                canvas.drawText(rightTxt, r.right - pad - subPaint.measureText(rightTxt), cy + dp(4f), subPaint)
            }
        }
    }

    private fun drawExpanded(canvas: Canvas, r: RectF, dark: Boolean) {
        clearHitboxes()
        when (activeCard) {
            TepiActiveCard.MEDIA -> drawMediaExpanded(canvas, r, dark)
            TepiActiveCard.NOTIFICATION -> drawAlertExpanded(canvas, r, dark)
            TepiActiveCard.SHELF -> drawShelfExpanded(canvas, r, dark)
            TepiActiveCard.ASSISTANT -> drawAssistantExpanded(canvas, r, dark)
            TepiActiveCard.QUICK_MENU -> drawQuickMenuExpanded(canvas, r, dark)
            TepiActiveCard.SYSTEM -> drawSystemExpanded(canvas, r, dark)
        }
    }

    private fun drawMediaExpanded(canvas: Canvas, r: RectF, dark: Boolean) {
        val pad = dp(16f)
        val artSize = dp(54f)
        tempRect.set(r.left + pad, r.top + pad, r.left + pad + artSize, r.top + pad + artSize)
        val bmp = media.art
        if (bmp != null && !bmp.isRecycled) {
            val save = canvas.save()
            canvas.clipPath(Path().apply { addRoundRect(tempRect, dp(14f), dp(14f), Path.Direction.CW) })
            canvas.drawBitmap(bmp, null, tempRect, iconPaint)
            canvas.restoreToCount(save)
        } else {
            accentPaint.shader = LinearGradient(tempRect.left, tempRect.top, tempRect.right, tempRect.bottom, accentStart(), accentEnd(), Shader.TileMode.CLAMP)
            canvas.drawRoundRect(tempRect, dp(14f), dp(14f), accentPaint)
            accentPaint.shader = null
        }

        val textX = tempRect.right + dp(12f)
        val textW = (r.right - textX - dp(46f)).coerceAtLeast(dp(40f))
        titlePaint.textSize = dp(14f)
        canvas.drawText(TextUtils.ellipsize(media.title.ifBlank { "Tidak ada media" }, titlePaint, textW, TextUtils.TruncateAt.END).toString(), textX, r.top + pad + dp(20f), titlePaint)
        subPaint.textSize = dp(11.5f)
        canvas.drawText(TextUtils.ellipsize(media.artist.ifBlank { media.pkg }, subPaint, textW, TextUtils.TruncateAt.END).toString(), textX, r.top + pad + dp(38f), subPaint)
        drawWaveform(canvas, r.right - pad - dp(28f), r.top + pad + dp(26f), dp(26f), dp(18f), 5, media.playing)

        var yCursor = tempRect.bottom + dp(12f)
        if (lyrics.currentLine.isNotBlank()) {
            titlePaint.textSize = dp(11.5f)
            val l1 = TextUtils.ellipsize(lyrics.currentLine, titlePaint, r.width() - pad * 2, TextUtils.TruncateAt.END).toString()
            canvas.drawText(l1, r.left + pad, yCursor + dp(10f), titlePaint)
            yCursor += dp(16f)
            if (lyrics.nextLine.isNotBlank()) {
                subPaint.textSize = dp(10.5f)
                val l2 = TextUtils.ellipsize(lyrics.nextLine, subPaint, r.width() - pad * 2, TextUtils.TruncateAt.END).toString()
                canvas.drawText(l2, r.left + pad, yCursor + dp(9f), subPaint)
            }
            yCursor += dp(16f)
        }

        val barLeft = r.left + pad
        val barRight = r.right - pad
        val barH = dp(4f)
        barPaint.color = if (dark) Color.argb(65, 255, 255, 255) else Color.argb(45, 15, 23, 42)
        canvas.drawRoundRect(barLeft, yCursor, barRight, yCursor + barH, dp(2f), dp(2f), barPaint)
        val dur = media.durationMs
        val pos = if (media.playing) TepiMediaMonitor.positionMs() else media.positionMs
        val frac = if (dur > 0L) (pos.toFloat() / dur.toFloat()).coerceIn(0f, 1f) else 0f
        barPaint.shader = LinearGradient(barLeft, yCursor, barRight, yCursor, accentStart(), accentEnd(), Shader.TileMode.CLAMP)
        canvas.drawRoundRect(barLeft, yCursor, barLeft + (barRight - barLeft) * frac, yCursor + barH, dp(2f), dp(2f), barPaint)
        barPaint.shader = null

        val btnY = yCursor + dp(28f)
        val btnH = dp(34f)
        val cx = r.centerX()
        val ghost = if (dark) Color.argb(42, 255, 255, 255) else Color.argb(26, 15, 23, 42)
        hitPrev.set(cx - dp(96f), btnY - btnH / 2f, cx - dp(40f), btnY + btnH / 2f)
        hitPlay.set(cx - dp(30f), btnY - btnH / 2f, cx + dp(30f), btnY + btnH / 2f)
        hitNext.set(cx + dp(40f), btnY - btnH / 2f, cx + dp(96f), btnY + btnH / 2f)
        drawPillButton(canvas, hitPrev, "◀◀", ghost, if (dark) Color.WHITE else Color.parseColor("#0F172A"))
        drawPillButton(canvas, hitPlay, if (media.playing) "❚❚" else "▶", accentStart(), if (config.accentMode == "mono" && dark) Color.BLACK else Color.WHITE)
        drawPillButton(canvas, hitNext, "▶▶", ghost, if (dark) Color.WHITE else Color.parseColor("#0F172A"))
    }

    private fun drawAlertExpanded(canvas: Canvas, r: RectF, dark: Boolean) {
        val n = alert ?: return
        val pad = dp(16f)
        val showOtp = n.otpCode != null && config.showOtp && keyguard?.isKeyguardLocked != true
        accentPaint.color = if (n.isCall) Color.parseColor("#22C55E") else if (showOtp) Color.parseColor("#F59E0B") else accentStart()
        canvas.drawCircle(r.left + pad + dp(10f), r.top + pad + dp(12f), dp(10f), accentPaint)

        val tx = r.left + pad + dp(28f)
        val tw = (r.right - tx - pad).coerceAtLeast(dp(60f))
        titlePaint.textSize = dp(13.5f)
        canvas.drawText(TextUtils.ellipsize(n.title.ifBlank { n.appLabel }, titlePaint, tw, TextUtils.TruncateAt.END).toString(), tx, r.top + pad + dp(16f), titlePaint)
        subPaint.textSize = dp(11f)
        canvas.drawText(TextUtils.ellipsize(n.appLabel, subPaint, tw, TextUtils.TruncateAt.END).toString(), tx, r.top + pad + dp(32f), subPaint)

        subPaint.textSize = dp(12f)
        val bodyTxt = if (showOtp) "Kode verifikasi: ${n.otpCode} — ketuk Salin Kode" else n.text
        canvas.drawText(TextUtils.ellipsize(bodyTxt, subPaint, r.width() - pad * 2, TextUtils.TruncateAt.END).toString(), r.left + pad, r.top + pad + dp(56f), subPaint)

        val btnTop = r.bottom - dp(44f)
        val btnBot = r.bottom - dp(12f)
        val ghost = if (dark) Color.argb(45, 255, 255, 255) else Color.argb(26, 15, 23, 42)
        hitAction1.set(r.left + pad, btnTop, r.centerX() - dp(6f), btnBot)
        hitDismiss.set(r.centerX() + dp(6f), btnTop, r.right - pad, btnBot)
        drawPillButton(canvas, hitAction1, if (showOtp) "Salin Kode" else if (n.isCall) "Buka Panggilan" else "Buka", if (showOtp) Color.parseColor("#D97706") else Color.parseColor("#2563EB"), Color.WHITE)
        drawPillButton(canvas, hitDismiss, "Tutup", ghost, if (dark) Color.WHITE else Color.parseColor("#0F172A"))
    }

    private fun drawShelfExpanded(canvas: Canvas, r: RectF, dark: Boolean) {
        val pad = dp(14f)
        titlePaint.textSize = dp(13.5f)
        canvas.drawText("Rak Transfer File", r.left + pad, r.top + pad + dp(14f), titlePaint)

        val visible = shelf.take(2)
        var y = r.top + pad + dp(28f)
        if (visible.isEmpty()) {
            subPaint.textSize = dp(12f)
            canvas.drawText("Belum ada file di Rak.", r.left + pad, y + dp(16f), subPaint)
        } else {
            val ghost = if (dark) Color.argb(42, 255, 255, 255) else Color.argb(26, 15, 23, 42)
            for (item in visible) {
                titlePaint.textSize = dp(11.5f)
                val statusLabel = when (item.status) {
                    TepiTransferStatus.COMPLETED -> "Selesai"
                    TepiTransferStatus.CANCELLED -> "Dibatalkan"
                    TepiTransferStatus.FAILED -> "Gagal"
                    else -> "${item.progress}%"
                }
                val arrow = if (item.incoming) "↓ " else "↑ "
                canvas.drawText(TextUtils.ellipsize(arrow + item.title, titlePaint, r.width() - dp(120f), TextUtils.TruncateAt.END).toString(), r.left + pad, y + dp(12f), titlePaint)

                // Progress bar
                val barTop = y + dp(20f)
                val barRight = r.right - pad - dp(72f)
                barPaint.color = ghost
                canvas.drawRoundRect(r.left + pad, barTop, barRight, barTop + dp(4f), dp(2f), dp(2f), barPaint)
                barPaint.color = when (item.status) {
                    TepiTransferStatus.COMPLETED -> Color.parseColor("#22C55E")
                    TepiTransferStatus.CANCELLED, TepiTransferStatus.FAILED -> Color.parseColor("#EF4444")
                    else -> accentStart()
                }
                val fw = (barRight - (r.left + pad)) * (item.progress / 100f)
                canvas.drawRoundRect(r.left + pad, barTop, r.left + pad + fw, barTop + dp(4f), dp(2f), dp(2f), barPaint)

                val btnRect = RectF(r.right - pad - dp(64f), y + dp(2f), r.right - pad, y + dp(30f))
                when (item.status) {
                    TepiTransferStatus.TRANSFERRING, TepiTransferStatus.QUEUED -> {
                        drawPillButton(canvas, btnRect, "Batal", Color.argb(180, 220, 38, 38), Color.WHITE)
                        hitShelfBtn.add(btnRect to (item.id to "cancel"))
                    }
                    TepiTransferStatus.CANCELLED, TepiTransferStatus.FAILED -> {
                        drawPillButton(canvas, btnRect, "Ulangi", Color.argb(200, 37, 99, 235), Color.WHITE)
                        hitShelfBtn.add(btnRect to (item.id to "retry"))
                    }
                    else -> {
                        subPaint.textSize = dp(10.5f)
                        canvas.drawText(statusLabel, btnRect.left + dp(8f), y + dp(20f), subPaint)
                    }
                }
                y += dp(44f)
            }
        }
        val btnTop = r.bottom - dp(40f)
        hitDismiss.set(r.left + pad, btnTop, r.right - pad, r.bottom - dp(10f))
        drawPillButton(canvas, hitDismiss, "Tutup Rak", if (dark) Color.argb(45, 255, 255, 255) else Color.argb(26, 15, 23, 42), if (dark) Color.WHITE else Color.parseColor("#0F172A"))
    }

    private fun drawAssistantExpanded(canvas: Canvas, r: RectF, dark: Boolean) {
        val a = assistant ?: return
        val pad = dp(16f)
        accentPaint.shader = LinearGradient(r.left, r.top, r.left + dp(32f), r.top + dp(32f), accentStart(), accentEnd(), Shader.TileMode.CLAMP)
        canvas.drawCircle(r.left + pad + dp(12f), r.top + pad + dp(14f), dp(12f), accentPaint)
        accentPaint.shader = null
        titlePaint.textSize = dp(14f)
        canvas.drawText(a.title, r.left + pad + dp(32f), r.top + pad + dp(18f), titlePaint)
        drawWaveform(canvas, r.right - pad - dp(34f), r.top + pad + dp(14f), dp(30f), dp(18f), 5, a.phase != TepiAssistantPhase.REPLY)

        subPaint.textSize = dp(12.5f)
        canvas.drawText(TextUtils.ellipsize(a.message.ifBlank { "Asisten ROBIT siap membantu." }, subPaint, r.width() - pad * 2, TextUtils.TruncateAt.END).toString(), r.left + pad, r.top + pad + dp(56f), subPaint)
        val btnTop = r.bottom - dp(44f)
        hitDismiss.set(r.left + pad, btnTop, r.right - pad, r.bottom - dp(12f))
        drawPillButton(canvas, hitDismiss, "Selesai", if (dark) Color.argb(55, 255, 255, 255) else Color.argb(26, 15, 23, 42), if (dark) Color.WHITE else Color.parseColor("#0F172A"))
    }

    private fun drawSystemExpanded(canvas: Canvas, r: RectF, dark: Boolean) {
        val s = systemEvent ?: return
        val pad = dp(16f)
        accentPaint.color = s.accentHex
        canvas.drawCircle(r.left + pad + dp(8f), r.top + pad + dp(14f), dp(8f), accentPaint)
        titlePaint.textSize = dp(14.5f)
        canvas.drawText("${s.label} • ${s.value}", r.left + pad + dp(24f), r.top + pad + dp(19f), titlePaint)
        if (s.detail.isNotBlank()) {
            subPaint.textSize = dp(12f)
            canvas.drawText(TextUtils.ellipsize(s.detail, subPaint, r.width() - pad * 2, TextUtils.TruncateAt.END).toString(), r.left + pad, r.top + pad + dp(46f), subPaint)
        }
        val btnTop = r.bottom - dp(44f)
        val ghost = if (dark) Color.argb(45, 255, 255, 255) else Color.argb(26, 15, 23, 42)
        hitAction1.set(r.left + pad, btnTop, r.centerX() - dp(6f), r.bottom - dp(12f))
        hitDismiss.set(r.centerX() + dp(6f), btnTop, r.right - pad, r.bottom - dp(12f))
        drawPillButton(canvas, hitAction1, "Buka ROBIT", Color.argb(210, 14, 116, 144), Color.WHITE)
        drawPillButton(canvas, hitDismiss, "Sembunyi", ghost, if (dark) Color.WHITE else Color.parseColor("#0F172A"))
    }

    private fun drawQuickMenuExpanded(canvas: Canvas, r: RectF, dark: Boolean) {
        val pad = dp(14f)
        titlePaint.textSize = dp(13.5f)
        canvas.drawText("Aksi Cepat • ${TepiTranslator.label}", r.left + pad, r.top + pad + dp(14f), titlePaint)
        val gap = dp(8f)
        val btnW = (r.width() - pad * 2 - gap) / 2f
        val btnH = dp(38f)
        val row1Y = r.top + pad + dp(28f)
        val row2Y = row1Y + btnH + gap

        hitAction1.set(r.left + pad, row1Y, r.left + pad + btnW, row1Y + btnH)
        hitAction2.set(hitAction1.right + gap, row1Y, r.right - pad, row1Y + btnH)
        hitAction3.set(r.left + pad, row2Y, r.left + pad + btnW, row2Y + btnH)
        hitAction4.set(hitAction3.right + gap, row2Y, r.right - pad, row2Y + btnH)

        val ghost = if (dark) Color.argb(55, 255, 255, 255) else Color.argb(26, 15, 23, 42)
        drawPillButton(canvas, hitAction1, if (config.quickTranslate) "Terjemah Cepat" else "Asisten ROBIT", Color.argb(210, 6, 182, 212), Color.WHITE)
        drawPillButton(canvas, hitAction2, "Sembunyi 1 jam", ghost, if (dark) Color.WHITE else Color.parseColor("#0F172A"))
        drawPillButton(canvas, hitAction3, "Mode Bank", Color.argb(190, 217, 119, 6), Color.WHITE)
        drawPillButton(canvas, hitAction4, "Pengaturan", Color.argb(200, 99, 102, 241), Color.WHITE)
    }

    private fun drawPillButton(canvas: Canvas, rect: RectF, label: String, bg: Int, fg: Int) {
        bgPaint.color = bg
        canvas.drawRoundRect(rect, rect.height() / 2f, rect.height() / 2f, bgPaint)
        btnPaint.color = fg
        btnPaint.textSize = dp(11.5f)
        val fm = btnPaint.fontMetrics
        val baseline = rect.centerY() - (fm.ascent + fm.descent) / 2f
        canvas.drawText(label, rect.centerX(), baseline, btnPaint)
    }

    private fun drawWaveform(canvas: Canvas, startX: Float, cy: Float, totalW: Float, maxH: Float, count: Int, active: Boolean) {
        val gap = dp(2.2f)
        val barW = ((totalW - gap * (count - 1)) / count).coerceAtLeast(dp(2f))
        barPaint.shader = LinearGradient(startX, cy - maxH / 2f, startX + totalW, cy + maxH / 2f, accentStart(), accentEnd(), Shader.TileMode.CLAMP)
        for (i in 0 until count) {
            val h = if (active) (maxH * (0.35f + 0.65f * abs(sin(animPhase + i * 0.9f)))).coerceAtLeast(dp(3.5f)) else dp(3.5f)
            val x = startX + i * (barW + gap)
            canvas.drawRoundRect(x, cy - h / 2f, x + barW, cy + h / 2f, barW / 2f, barW / 2f, barPaint)
        }
        barPaint.shader = null
    }

    private fun clearHitboxes() {
        hitPrev.setEmpty(); hitPlay.setEmpty(); hitNext.setEmpty()
        hitDismiss.setEmpty(); hitAction1.setEmpty(); hitAction2.setEmpty()
        hitAction3.setEmpty(); hitAction4.setEmpty()
        hitShelfBtn.clear()
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_OUTSIDE -> {
                if (previewOverride == null && mode == TepiCapsuleMode.EXPANDED) collapse()
                return false
            }
            MotionEvent.ACTION_DOWN -> {
                downX = event.x; downY = event.y; downTime = SystemClock.uptimeMillis()
                dragging = false; longPressed = false
                main.removeCallbacks(longPressTask)
                main.postDelayed(longPressTask, longPressTimeout)
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (abs(event.x - downX) > touchSlop || abs(event.y - downY) > touchSlop) {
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
                if (dragging) {
                    if (abs(dx) > abs(dy) && abs(dx) > dp(28f)) {
                        cycleCard(if (dx < 0f) 1 else -1)
                        return true
                    } else if (dy < -dp(24f)) {
                        if (mode == TepiCapsuleMode.EXPANDED) collapse()
                        else if (activeCard == TepiActiveCard.NOTIFICATION) TepiStateHub.clearAlert()
                        else if (activeCard == TepiActiveCard.ASSISTANT) RobitAssistantHook.dismiss()
                        return true
                    }
                }
                if (SystemClock.uptimeMillis() - downTime < 450L) handleTap(event.x, event.y)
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
            if (!hasActiveContent()) activeCard = TepiActiveCard.QUICK_MENU
            mode = TepiCapsuleMode.EXPANDED
            syncTargets(TepiTune.OPEN)
            armAutoCollapse(8000L)
            return
        }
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
                    val otp = alert?.otpCode
                    if (otp != null && config.showOtp && keyguard?.isKeyguardLocked != true) {
                        val cm = hostCtx.getSystemService(ClipboardManager::class.java)
                        cm?.setPrimaryClip(ClipData.newPlainText("OTP", otp))
                        Toast.makeText(hostCtx, "Kode OTP $otp disalin", Toast.LENGTH_SHORT).show()
                    } else {
                        try { alert?.contentIntent?.send() } catch (_: Throwable) { }
                    }
                    TepiStateHub.clearAlert()
                    collapse()
                }
                else -> collapse()
            }
            TepiActiveCard.SHELF -> {
                val hit = hitShelfBtn.firstOrNull { (rect, _) -> rect.contains(x, y) }
                if (hit != null) {
                    val (id, action) = hit.second
                    if (action == "cancel") TepiShelfStore.cancel(id) else TepiShelfStore.retry(id)
                    armAutoCollapse(8000L)
                } else if (hitDismiss.contains(x, y)) {
                    collapse()
                }
            }
            TepiActiveCard.ASSISTANT -> {
                if (hitDismiss.contains(x, y)) RobitAssistantHook.dismiss()
                collapse()
            }
            TepiActiveCard.SYSTEM -> when {
                hitDismiss.contains(x, y) -> { TepiStateHub.clearSystemEvent(); collapse() }
                hitAction1.contains(x, y) -> { openRobitApp(); collapse() }
                else -> collapse()
            }
            TepiActiveCard.QUICK_MENU -> when {
                hitAction1.contains(x, y) -> {
                    if (config.quickTranslate) triggerQuickTranslate() else RobitAssistantHook.showListening("Asisten ROBIT siap membantu!")
                    collapse()
                }
                hitAction2.contains(x, y) -> { TepiStateHub.hideTemporarily(60 * 60_000L); collapse() }
                hitAction3.contains(x, y) -> { TepiAccessibilityService.instance?.stepAside(null); collapse() }
                hitAction4.contains(x, y) -> { openRobitApp(); collapse() }
                else -> collapse()
            }
        }
    }

    private fun cycleCard(step: Int) {
        val cards = availableCards()
        if (cards.isEmpty()) return
        val idx = cards.indexOf(activeCard).coerceAtLeast(0)
        activeCard = cards[(idx + step + cards.size) % cards.size]
        performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        syncTargets(TepiTune.SNAPPY)
        if (mode == TepiCapsuleMode.EXPANDED) armAutoCollapse(8000L)
    }

    private fun collapse() {
        main.removeCallbacks(autoCollapse)
        mode = if (hasActiveContent()) TepiCapsuleMode.COMPACT else TepiCapsuleMode.COLLAPSED
        if (activeCard == TepiActiveCard.QUICK_MENU) activeCard = availableCards().firstOrNull() ?: TepiActiveCard.MEDIA
        syncTargets(TepiTune.CLOSE)
    }

    private fun openRobitApp() {
        try {
            hostCtx.startActivity(Intent(hostCtx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP))
        } catch (_: Throwable) { }
    }

    private fun triggerQuickTranslate() {
        val cm = hostCtx.getSystemService(ClipboardManager::class.java)
        val text = cm?.primaryClip?.getItemAt(0)?.coerceToText(hostCtx)?.toString()?.trim().orEmpty()
        TepiTranslator.translate(hostCtx, text, "id") { result ->
            result.onSuccess { out ->
                if (TepiTranslator.isOnDevice) {
                    RobitAssistantHook.showReply("Terjemahan (On-Device)", out)
                }
            }.onFailure { err ->
                RobitAssistantHook.showReply("Terjemah Cepat", err.message ?: "Gagal menerjemahkan.")
            }
        }
    }

    private fun dp(v: Float): Float = v * density

    private data class Quint<A, B, C, D, E>(val a: A, val b: B, val c: C, val d: D, val e: E)
}
