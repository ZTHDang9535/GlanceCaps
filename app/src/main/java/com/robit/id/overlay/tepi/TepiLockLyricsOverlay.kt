/*
 * Adapted from Tepi untuk Android (https://github.com/odlaver/tepi-android)
 * Copyright (c) 2026 R. Revaldo Vabiansyah (odlaver)
 * Licensed under the MIT License.
 */
package com.robit.id.overlay.tepi

import android.annotation.SuppressLint
import android.app.KeyguardManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import androidx.core.app.NotificationCompat
import com.robit.id.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/**
 * Large floating synced lyrics overlay on the lock screen.
 * Automatically places itself in free space avoiding notification cards, and
 * falls back to a quiet notification when AccessibilityService is off.
 */
@SuppressLint("ViewConstructor")
class TepiLockLyricsOverlay(
    private val hostCtx: Context,
) : View(hostCtx) {

    private val wm = hostCtx.getSystemService(WindowManager::class.java)
    private val keyguard = hostCtx.getSystemService(KeyguardManager::class.java)
    private val main = Handler(Looper.getMainLooper())
    private val density = resources.displayMetrics.density
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private var config = TepiStateHub.config.value
    private var media = TepiStateHub.media.value
    private var lyrics = TepiStateHub.lyrics.value
    private var notifCount = TepiStateHub.notificationCount.value
    private var attached = false

    private val linePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        setShadowLayer(12f, 0f, 3f, Color.argb(180, 0, 0, 0))
    }
    private val nextPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(165, 226, 232, 240)
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
        setShadowLayer(8f, 0f, 2f, Color.argb(150, 0, 0, 0))
    }

    private val lp = WindowManager.LayoutParams(
        WindowManager.LayoutParams.MATCH_PARENT,
        WindowManager.LayoutParams.WRAP_CONTENT,
        WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
            WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
        PixelFormat.TRANSLUCENT,
    ).apply {
        gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
        title = "ROBIT_Lock_Lyrics"
        if (Build.VERSION.SDK_INT >= 30) {
            layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            fitInsetsTypes = 0
        }
    }

    private val poll = object : Runnable {
        override fun run() {
            syncVisibility()
            main.postDelayed(this, 1000L)
        }
    }

    fun attach() {
        if (attached) return
        try {
            wm.addView(this, lp)
            attached = true
            scope.launch { TepiStateHub.config.collectLatest { config = it; syncVisibility() } }
            scope.launch { TepiStateHub.media.collectLatest { media = it; syncVisibility() } }
            scope.launch { TepiStateHub.lyrics.collectLatest { lyrics = it; syncVisibility() } }
            scope.launch { TepiStateHub.notificationCount.collectLatest { notifCount = it; syncVisibility() } }
            main.post(poll)
        } catch (_: Throwable) { }
    }

    fun detach() {
        if (!attached) return
        attached = false
        main.removeCallbacks(poll)
        scope.cancel()
        TepiStateHub.reportLockLyricsActive(false)
        try { wm.removeView(this) } catch (_: Throwable) { }
    }

    private fun syncVisibility() {
        if (!attached) return
        val locked = keyguard?.isKeyguardLocked == true
        val show = config.enabled &&
            config.lockLyricsEnabled &&
            locked &&
            media.active &&
            media.playing &&
            lyrics.currentLine.isNotBlank() &&
            notifCount < 5 // Hide when notification cards fill the lock screen

        if (!show) {
            visibility = INVISIBLE
            TepiStateHub.reportLockLyricsActive(false)
            return
        }

        // Dynamic placement avoiding notification cards
        val screenH = resources.displayMetrics.heightPixels
        val yTarget = when {
            config.lockLyricsPos == "top" -> (screenH * 0.24f).toInt()
            config.lockLyricsPos == "middle" && notifCount == 0 -> (screenH * 0.44f).toInt()
            notifCount >= 2 -> (screenH * 0.72f).toInt()
            else -> (screenH * 0.66f).toInt()
        }
        if (lp.y != yTarget) {
            lp.y = yTarget
            try { wm.updateViewLayout(this, lp) } catch (_: Throwable) { }
        }
        visibility = VISIBLE
        TepiStateHub.reportLockLyricsActive(true)
        invalidate()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = resources.displayMetrics.widthPixels
        val h = (160 * density).toInt()
        setMeasuredDimension(w, h)
    }

    override fun onDraw(canvas: Canvas) {
        val cur = lyrics.currentLine
        if (cur.isBlank()) return
        val pad = 28f * density
        val maxW = (width - pad * 2).toInt().coerceAtLeast(100)

        linePaint.textSize = config.lockLyricsSizeSp.coerceIn(16f, 34f) * resources.displayMetrics.density * 0.95f
        linePaint.color = if (config.accentMode == "album") media.accentColor else Color.WHITE
        val curLayout = StaticLayout.Builder.obtain(cur, 0, cur.length, linePaint, maxW)
            .setAlignment(Layout.Alignment.ALIGN_CENTER)
            .setMaxLines(2)
            .build()

        var y = 12f * density
        canvas.save()
        canvas.translate(pad, y)
        curLayout.draw(canvas)
        canvas.restore()
        y += curLayout.height + 8f * density

        val nxt = lyrics.nextLine
        if (nxt.isNotBlank()) {
            nextPaint.textSize = (config.lockLyricsSizeSp * 0.62f).coerceIn(12f, 20f) * resources.displayMetrics.density * 0.95f
            val nxtLayout = StaticLayout.Builder.obtain(nxt, 0, nxt.length, nextPaint, maxW)
                .setAlignment(Layout.Alignment.ALIGN_CENTER)
                .setMaxLines(1)
                .build()
            canvas.save()
            canvas.translate(pad, y)
            nxtLayout.draw(canvas)
            canvas.restore()
        }
    }

    companion object {
        private const val CH_LOCK_LYRICS = "robit_lock_lyrics"
        private const val ID_LOCK_LYRICS = 9942

        fun postQuietFallback(ctx: Context, line: String, title: String, active: Boolean) {
            try {
                val nm = ctx.getSystemService(NotificationManager::class.java) ?: return
                if (!active || line.isBlank()) {
                    nm.cancel(ID_LOCK_LYRICS)
                    return
                }
                if (Build.VERSION.SDK_INT >= 26) {
                    val ch = NotificationChannel(CH_LOCK_LYRICS, "Lirik Layar Kunci", NotificationManager.IMPORTANCE_LOW).apply {
                        setShowBadge(false)
                        enableVibration(false)
                        setSound(null, null)
                    }
                    nm.createNotificationChannel(ch)
                }
                val n = NotificationCompat.Builder(ctx, CH_LOCK_LYRICS)
                    .setSmallIcon(R.drawable.ic_rocket)
                    .setContentTitle(line)
                    .setContentText(title)
                    .setSilent(true)
                    .setOngoing(true)
                    .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                    .build()
                nm.notify(ID_LOCK_LYRICS, n)
            } catch (_: Throwable) { }
        }
    }
}
