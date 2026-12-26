package com.robit.id.island

import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import android.os.SystemClock
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.robit.id.CrashLog
import com.robit.id.battery.BatteryReader
import com.robit.id.battery.ChargeEstimator
import com.robit.id.data.ModulePrefs
import com.robit.id.match.MatchTracker
import com.robit.id.update.UpdateChecker
import com.robit.id.weather.AlertTracker
import com.robit.id.weather.WeatherSchedule
import com.robit.id.weather.WeatherTracker
import com.robit.id.steps.StepSensor
import com.robit.id.steps.StepStore
import com.robit.id.steps.Steps
import com.robit.id.prayer.PrayerTimes
import com.robit.id.timer.TimerController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class RobitService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var job: Job? = null
    private val estimator = ChargeEstimator()
    private val stepSensor by lazy { StepSensor(this) }
    private val connMonitor by lazy { ConnectivityMonitor(this) }
    private var matchShown = false
    private var lastMatchState = ""
    private var weatherShown = false
    private var lastWeatherSig = ""
    private var alertShown = false
    private var lastAlertSig = ""
    private var lastAlertId = ""
    private var wasHold = false
    private var lastChargingPost = 0L
    private var lastChargingLevel = -1
    private var resuming = false
    private var lastMatchSig = ""
    private var lastScoreKey = ""
    private var matchFinishedAt = 0L
    private var lastEta: Int? = null
    private var lastEtaAt = 0L
    private var shownW = 0f
    private var shownWAt = 0L
    private var walkBaseAt = 0L
    private var walkBaseSteps = 0
    private var walkingUntil = 0L

    private var chargingShown = false
    private var tempShown = false
    private var stepsShown = false
    private var lastServiceText = ""
    private var lastChargingSig = ""
    private var lastTempSig = ""
    private var lastStepsSig = ""
    private var lastPrayerSig = ""
    private var prayerShown = false
    private var smoothW = 0f
    private var lastSteps = -1
    private var lastStepChangeAt = 0L

    override fun onBind(intent: Intent?): IBinder? = null

    private inline fun guard(tag: String, block: () -> Unit) {
        try {
            block()
        } catch (e: Throwable) {
            CrashLog.append(this, "service.$tag", e)
        }
    }

    @Volatile private var screenOn = true
    private var screenReceiverRegistered = false

    private val screenReceiver = object : android.content.BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_SCREEN_OFF -> {
                    screenOn = false
                    com.robit.id.lyrics.LyricsController.onScreenOff(this@RobitService)
                }
                Intent.ACTION_SCREEN_ON -> {
                    screenOn = true
                    com.robit.id.lyrics.LyricsController.onScreenOn(this@RobitService)
                    scope.launch {
                        try {
                            tick()
                            ConnectivityMonitor.notifyHotspotChanged()
                        } catch (e: Throwable) {
                            CrashLog.append(this@RobitService, "service.screenOn", e)
                        }
                    }
                }
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {

        try {
            val p = ModulePrefs(this)
            RobitNotifications.ensureChannels(this)
            val n = RobitNotifications.serviceNotification(this, p)
            lastServiceText = n.extras.getCharSequence("android.text")?.toString() ?: ""
            ServiceCompat.startForeground(
                this, RobitNotifications.ID_SERVICE, n,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } catch (e: Throwable) {
            CrashLog.append(this, "service.startForeground", e)
            stopSelf()
            return START_NOT_STICKY
        }

        if (!screenReceiverRegistered) {
            try {
                val pm = getSystemService(android.os.PowerManager::class.java)
                screenOn = pm?.isInteractive != false
                val filter = android.content.IntentFilter().apply {
                    addAction(Intent.ACTION_SCREEN_OFF)
                    addAction(Intent.ACTION_SCREEN_ON)
                }
                ContextCompat.registerReceiver(this, screenReceiver, filter, ContextCompat.RECEIVER_EXPORTED)
                screenReceiverRegistered = true
            } catch (e: Throwable) {
                CrashLog.append(this, "service.screenReceiver", e)
            }
        }

        if (job == null) {
            job = scope.launch {
                val pm = getSystemService(android.os.PowerManager::class.java)
                while (isActive) {
                    var nextDelay = 6000L
                    try {
                        val interactive = screenOn && (pm?.isInteractive != false)
                        if (interactive) {
                            val charging = BatteryReader.read(this@RobitService).charging
                            tick()
                            nextDelay = when {
                                TimerController.isRunning() -> 1000L
                                charging -> 3000L
                                else -> 6000L
                            }
                        } else {
                            // Screen is off: do NOT call tick() or notify(); let existing islands sit still
                            nextDelay = 15_000L
                        }
                    } catch (e: Throwable) {
                        CrashLog.append(this@RobitService, "service.tick", e)
                    }
                    delay(nextDelay)
                }
            }
        }
        return START_STICKY
    }

    private fun tick() {
        val p = ModulePrefs(this)
        if (!p.chargingEnabled && !p.tempEnabled && !p.stepsEnabled && !p.connEnabled &&
            !p.matchEnabled && !p.weatherEnabled && !p.pinnedEnabled &&
            !p.privacyEnabled && !p.lockIslandEnabled && !p.prayerEnabled &&
            !TimerController.isActive()
        ) {
            stopSelf()
            return
        }
        val nm = getSystemService(NotificationManager::class.java)
        if (p.connEnabled) connMonitor.start() else connMonitor.stop()
        val raw = BatteryReader.read(this)
        val tNow = SystemClock.elapsedRealtime()
        if (!raw.charging) {
            estimator.reset()
            smoothW = 0f
            shownW = 0f
            lastEta = null
        }

        smoothW = if (smoothW == 0f) raw.watts else smoothW * 0.6f + raw.watts * 0.4f
        val shownNow = if (shownW > 0f && Math.abs(smoothW - shownW) < 0.5f && tNow - shownWAt < 20_000L) {
            shownW
        } else {
            shownW = smoothW
            shownWAt = tNow
            smoothW
        }
        val s = raw.copy(watts = shownNow)
        val rawEta = estimator.etaMinutes(raw)
        if (rawEta != null) {
            lastEta = rawEta
            lastEtaAt = tNow
        }
        val eta = rawEta ?: lastEta.takeIf { s.charging && tNow - lastEtaAt < 120_000L }
        val live = !RobitNotifications.useHyper(p)
        val merged = p.tempEnabled && p.tempMerge && !live
        val hold = ConnectivityMonitor.showing()
        if (hold != wasHold) {
            wasHold = hold
            if (hold) {
                listOf(
                    RobitNotifications.ID_CHARGING, RobitNotifications.ID_TEMP, RobitNotifications.ID_STEPS,
                    RobitNotifications.ID_MATCH, RobitNotifications.ID_WEATHER, RobitNotifications.ID_ALERT,
                    RobitNotifications.ID_PINNED
                ).forEach { nm.cancel(it) }
                chargingShown = false
                lastChargingSig = ""
                tempShown = false
                lastTempSig = ""
                stepsShown = false
                lastStepsSig = ""
                matchShown = false
                lastMatchSig = ""
                weatherShown = false
                lastWeatherSig = ""
                alertShown = false
                lastAlertSig = ""
                PinnedController.forget()
            } else {
                resuming = true
            }
        }

        val activeIds = try {
            nm.activeNotifications.map { it.id }.toSet()
        } catch (e: Throwable) {
            null
        }
        if (activeIds != null && !hold) {
            val now = SystemClock.elapsedRealtime()
            fun vanished(id: Int) = id !in activeIds && now - IslandPoster.lastPostAt(id) > 25_000L
            if (chargingShown && vanished(RobitNotifications.ID_CHARGING)) { chargingShown = false; lastChargingSig = ""; resuming = true }
            if (tempShown && vanished(RobitNotifications.ID_TEMP)) { tempShown = false; lastTempSig = ""; resuming = true }
            if (stepsShown && vanished(RobitNotifications.ID_STEPS)) { stepsShown = false; lastStepsSig = ""; resuming = true }
            if (matchShown && vanished(RobitNotifications.ID_MATCH)) { matchShown = false; lastMatchSig = ""; resuming = true }
            if (weatherShown && vanished(RobitNotifications.ID_WEATHER)) { weatherShown = false; lastWeatherSig = ""; resuming = true }
            if (alertShown && vanished(RobitNotifications.ID_ALERT)) { alertShown = false; lastAlertSig = ""; resuming = true }
        }

        guard("charging") {
            if (p.chargingEnabled && s.charging) {
                val sig = RobitNotifications.chargingSignature(this, s, eta, p, merged)
                val nowMs = SystemClock.elapsedRealtime()
                val calm = chargingShown && nowMs - lastChargingPost < 15_000L && s.level == lastChargingLevel
                if ((!chargingShown || sig != lastChargingSig) && !hold && !calm) {
                    IslandPoster.post(this, RobitNotifications.ID_CHARGING,
                        RobitNotifications.charging(this, s, eta, p, merged, expand = !chargingShown && !resuming)
                    )
                    lastChargingSig = sig
                    lastChargingPost = nowMs
                    lastChargingLevel = s.level
                    chargingShown = true
                }
            } else {
                if (chargingShown) nm.cancel(RobitNotifications.ID_CHARGING)
                chargingShown = false
                lastChargingSig = ""
                lastChargingLevel = -1
            }
        }

        guard("temp") {
            val showTemp = p.tempEnabled && (live || !p.tempMerge) && (!p.tempOnlyCharging || s.charging)
            if (showTemp) {
                val sig = RobitNotifications.temperatureSignature(s, p)
                if ((!tempShown || sig != lastTempSig) && !hold) {
                    IslandPoster.post(this, RobitNotifications.ID_TEMP,
                        RobitNotifications.temperature(this, s, p, expand = !tempShown && !resuming)
                    )
                    lastTempSig = sig
                    tempShown = true
                }
            } else {
                if (tempShown) nm.cancel(RobitNotifications.ID_TEMP)
                tempShown = false
                lastTempSig = ""
            }
        }

        guard("steps") {
            if (p.stepsEnabled) {
                stepSensor.start()
                val r = Steps.read(this)
                val now = SystemClock.elapsedRealtime()
                if (r != null) {
                    if (r.steps != lastSteps) {
                        if (lastSteps >= 0) lastStepChangeAt = now
                        lastSteps = r.steps
                    }
                    if (now - walkBaseAt > 60_000L || r.steps < walkBaseSteps) {
                        walkBaseAt = now
                        walkBaseSteps = r.steps
                    }
                    if (r.steps - walkBaseSteps >= 12) walkingUntil = now + 3 * 60_000L
                    val walking = now < walkingUntil
                    if (p.stepAlways || walking) {
                        val goalHit = r.steps >= p.stepGoal && p.stepPopOnGoal && StepStore.markGoalOnce(this)
                        val sig = RobitNotifications.stepsSignature(r.steps, p)
                        if ((!stepsShown || sig != lastStepsSig || goalHit) && !hold) {
                            IslandPoster.post(this, RobitNotifications.ID_STEPS,
                                RobitNotifications.steps(this, r.steps, p, expand = (!stepsShown && !resuming && p.stepAlways) || goalHit)
                            )
                            lastStepsSig = sig
                            stepsShown = true
                        }
                    } else {
                        if (stepsShown) nm.cancel(RobitNotifications.ID_STEPS)
                        stepsShown = false
                        lastStepsSig = ""
                    }
                } else {
                    if (stepsShown) nm.cancel(RobitNotifications.ID_STEPS)
                    stepsShown = false
                    lastStepsSig = ""
                }
            } else {
                stepSensor.stop()
                if (stepsShown) nm.cancel(RobitNotifications.ID_STEPS)
                stepsShown = false
                lastStepsSig = ""
                lastSteps = -1
                walkBaseAt = 0L
                walkingUntil = 0L
            }
        }

        guard("match") {
            if (p.matchEnabled && p.matchId.isNotBlank()) {
                MatchTracker.refresh(this, p)
                val m = MatchTracker.current
                if (m != null) {
                    val clockNow = SystemClock.elapsedRealtime()
                    if (m.finished) {
                        if (matchFinishedAt == 0L) matchFinishedAt = clockNow
                    } else {
                        matchFinishedAt = 0L
                    }
                    val expired = m.finished && clockNow - matchFinishedAt > 10 * 60_000L
                    if (expired) {
                        if (matchShown) nm.cancel(RobitNotifications.ID_MATCH)
                        matchShown = false
                        lastMatchSig = ""
                    } else if (!hold) {
                        val sig = RobitNotifications.matchSignature(this, m, p, MatchTracker.pair != null)
                        if (!matchShown || sig != lastMatchSig) {
                            val scoreKey = m.homeScore + "-" + m.awayScore
                            val goal = matchShown && m.live && (scoreKey != lastScoreKey || lastMatchState == "pre")
                            IslandPoster.post(this, RobitNotifications.ID_MATCH,
                                RobitNotifications.match(this, m, MatchTracker.home, MatchTracker.away, MatchTracker.pair, p, (!matchShown && !resuming) || goal)
                            )
                            lastScoreKey = scoreKey
                            lastMatchState = m.state
                            lastMatchSig = sig
                            matchShown = true
                        }
                    }
                }
            } else {
                if (matchShown) nm.cancel(RobitNotifications.ID_MATCH)
                matchShown = false
                lastMatchSig = ""
                matchFinishedAt = 0L
            }
        }

        guard("weather") {
            val located = p.weatherLat.isNotBlank()
            if (p.weatherEnabled && located) WeatherTracker.refresh(this, p)
            if (p.weatherEnabled && located && WeatherSchedule.active(p)) {
                val w = WeatherTracker.current
                if (w != null && !hold) {
                    val sig = RobitNotifications.weatherSignature(this, w, p)
                    if (!weatherShown || sig != lastWeatherSig) {
                        IslandPoster.post(this, RobitNotifications.ID_WEATHER, RobitNotifications.weather(this, w, p, !weatherShown && !resuming))
                        lastWeatherSig = sig
                        weatherShown = true
                    }
                }
            } else {
                if (weatherShown) nm.cancel(RobitNotifications.ID_WEATHER)
                weatherShown = false
                lastWeatherSig = ""
            }
        }

        guard("alerts") {
            if (p.weatherEnabled && p.alertsEnabled && p.weatherLat.isNotBlank()) {
                AlertTracker.refresh(this, p)
                val a = AlertTracker.current
                if (a != null && !hold) {
                    val sig = RobitNotifications.alertSignature(a, p)
                    if (!alertShown || sig != lastAlertSig) {
                        IslandPoster.post(this, RobitNotifications.ID_ALERT,
                            RobitNotifications.alert(this, a, p, expand = (!alertShown && !resuming) || a.id != lastAlertId)
                        )
                        lastAlertSig = sig
                        lastAlertId = a.id
                        alertShown = true
                    }
                } else if (a == null) {
                    if (alertShown) nm.cancel(RobitNotifications.ID_ALERT)
                    alertShown = false
                    lastAlertSig = ""
                    lastAlertId = ""
                }
            } else {
                if (alertShown) nm.cancel(RobitNotifications.ID_ALERT)
                alertShown = false
                lastAlertSig = ""
                lastAlertId = ""
            }
        }

        guard("pinned") { PinnedController.refresh(this) }

        guard("update") {
            UpdateChecker.refresh(this, p)
            val u = UpdateChecker.available(this, p)
            if (u != null && p.updateIsland && p.updateIslandShown != u.version && p.islandMode != "tepi") {
                p.updateIslandShown = u.version
                IslandPoster.post(this, RobitNotifications.ID_UPDATE, RobitNotifications.update(this, u.version, p))
            }
        }

        guard("timer") {
            if (TimerController.isActive()) {
                TimerController.tick(this)
            }
        }

        guard("prayer") {
            val next = PrayerTimes.activeCountdown(p)
            if (next != null && p.islandMode != "tepi" && !hold) {
                val sig = "${next.name}|${next.minutesLeft}|${next.timeText}|${p.islandMode}"
                if (!prayerShown || sig != lastPrayerSig) {
                    IslandPoster.post(
                        this,
                        RobitNotifications.ID_PRAYER,
                        RobitNotifications.simpleIsland(
                            ctx = this,
                            title = next.name,
                            subtitle = "${next.minutesLeft} mnt • ${next.timeText}",
                            accentHex = "#10B981",
                            progress = null,
                            contentIntent = null,
                            iconKind = IslandIcons.Kind.MOSQUE,
                            smallIconRes = com.robit.id.R.drawable.ic_mosque,
                            picKey = RobitNotifications.PIC_PRAYER,
                            business = "robit_prayer"
                        )
                    )
                    lastPrayerSig = sig
                    prayerShown = true
                }
            } else {
                if (prayerShown) nm.cancel(RobitNotifications.ID_PRAYER)
                prayerShown = false
                lastPrayerSig = ""
            }
        }

        resuming = false

        guard("recover") { if (p.xmsfPending) ShizukuWorkaround.recover(this) }

        val sn = RobitNotifications.serviceNotification(this, p)
        val text = sn.extras.getCharSequence("android.text")?.toString() ?: ""
        if (text != lastServiceText) {
            lastServiceText = text
            nm.notify(RobitNotifications.ID_SERVICE, sn)
        }
    }

    override fun onDestroy() {
        job?.cancel()
        scope.cancel()
        if (screenReceiverRegistered) {
            try { unregisterReceiver(screenReceiver) } catch (_: Throwable) { }
            screenReceiverRegistered = false
        }
        try { stepSensor.stop() } catch (e: Throwable) { }
        try { connMonitor.stop() } catch (e: Throwable) { }
        try { privacyMonitor?.stop() } catch (e: Throwable) { }
        try {
            val nm = getSystemService(NotificationManager::class.java)
            nm.cancel(RobitNotifications.ID_CHARGING)
            nm.cancel(RobitNotifications.ID_TEMP)
            nm.cancel(RobitNotifications.ID_STEPS)
            nm.cancel(RobitNotifications.ID_MATCH)
            nm.cancel(RobitNotifications.ID_WEATHER)
            nm.cancel(RobitNotifications.ID_ALERT)
            nm.cancel(RobitNotifications.ID_UPDATE)
            nm.cancel(RobitNotifications.ID_PINNED)
            nm.cancel(RobitNotifications.ID_PRIVACY)
            nm.cancel(RobitNotifications.ID_LOCK)
            nm.cancel(RobitNotifications.ID_DOWNLOAD)
            nm.cancel(RobitNotifications.ID_MIRROR)
            nm.cancel(RobitNotifications.ID_TIMER)
            nm.cancel(RobitNotifications.ID_MAPS)
            nm.cancel(RobitNotifications.ID_PRAYER)
            nm.cancel(RobitNotifications.ID_HOTSPOT)
            nm.cancel(RobitNotifications.ID_LYRICS)
            com.robit.id.lyrics.LyricsController.clear(this)
            PinnedController.forget()
        } catch (e: Throwable) { }
        super.onDestroy()
    }

    companion object {
        private var privacyMonitor: PrivacyMonitor? = null

        fun sync(ctx: Context) {
            try {
                val p = ModulePrefs(ctx)
                val intent = Intent(ctx, RobitService::class.java)
                val needPrivacy = p.privacyEnabled || p.lockIslandEnabled
                if (needPrivacy) {
                    if (privacyMonitor == null) privacyMonitor = PrivacyMonitor(ctx)
                    privacyMonitor?.start()
                } else {
                    privacyMonitor?.stop()
                }
                if (p.chargingEnabled || p.tempEnabled || p.stepsEnabled || p.connEnabled ||
                    p.matchEnabled || p.weatherEnabled || p.pinnedEnabled || needPrivacy ||
                    p.prayerEnabled || TimerController.isActive()
                ) {
                    ContextCompat.startForegroundService(ctx, intent)
                } else {
                    ctx.stopService(intent)
                }
            } catch (e: Throwable) {

                CrashLog.append(ctx, "service.sync", e)
            }
        }
    }
}
