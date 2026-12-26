package com.robit.id

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.runtime.SideEffect
import androidx.activity.SystemBarStyle
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.Crossfade
import androidx.compose.animation.scaleOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.WindowInsets
import com.robit.id.ui.UiDim
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.background
import androidx.compose.animation.togetherWith
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.fadeOut
import androidx.compose.animation.fadeIn
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import com.robit.id.ui.LocalMiuixBackdrop
import com.robit.id.ui.isGlass
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import androidx.core.content.ContextCompat
import com.robit.id.battery.BatteryReader
import com.robit.id.battery.ChargeEstimator
import com.robit.id.data.ModulePrefs
import androidx.health.connect.client.PermissionController
import com.robit.id.island.ConnectivityMonitor
import com.robit.id.steps.HealthSteps
import com.robit.id.island.RobitNotifications
import com.robit.id.island.IslandSupport
import com.robit.id.island.RobitService
import com.robit.id.island.WallpaperStore
import com.robit.id.steps.StepReading
import com.robit.id.steps.StepSensor
import com.robit.id.steps.Steps
import com.robit.id.ui.AboutScreen
import com.robit.id.ui.AppTabBar
import com.robit.id.ui.RobitTheme
import com.robit.id.ui.UiState
import com.robit.id.ui.appVersionInfo
import com.robit.id.ui.SetupFlow
import com.robit.id.ui.SetupMode
import com.robit.id.ui.SetupState
import com.robit.id.ui.appDark
import com.robit.id.ui.LocalOpenModule
import com.robit.id.ui.DialogLayer
import com.robit.id.ui.ChargingPage
import com.robit.id.ui.ConnectivityPage
import com.robit.id.ui.RobitDialog
import com.robit.id.ui.PinnedPage
import com.robit.id.ui.CallsPage
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.collectAsState
import com.robit.id.update.UpdateChecker
import com.robit.id.update.UpdateDownloadState
import com.robit.id.ui.MatchPage
import com.robit.id.ui.WeatherPage
import com.robit.id.ui.Checks
import com.robit.id.ui.Haptics
import com.robit.id.ui.ModulesScreen
import com.robit.id.ui.SettingsScreen
import com.robit.id.ui.StepsPage
import com.robit.id.ui.TempPage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    private fun requestMaxRefreshRate() {
        try {
            @Suppress("DEPRECATION")
            val d = if (Build.VERSION.SDK_INT >= 30) display else windowManager.defaultDisplay
            if (d == null) return
            val cur = d.mode
            val best = d.supportedModes
                .filter { it.physicalWidth == cur.physicalWidth && it.physicalHeight == cur.physicalHeight }
                .maxByOrNull { it.refreshRate } ?: return
            val lp = window.attributes
            lp.preferredDisplayModeId = best.modeId
            lp.preferredRefreshRate = best.refreshRate
            window.attributes = lp
        } catch (e: Throwable) { }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestMaxRefreshRate()
        enableEdgeToEdge()
        val startPrefs = ModulePrefs(this)
        UiState.load(startPrefs)
        com.robit.id.i18n.Lang.load(startPrefs)
        val versionCode = appVersionInfo(this).first
        SetupState.mode = when {
            startPrefs.setupDoneVersion == 0 || !startPrefs.termsAccepted -> SetupMode.FULL
            startPrefs.setupDoneVersion < versionCode -> SetupMode.WHATS_NEW
            else -> null
        }
        setContent {
            val dark = appDark()
            SideEffect {
                val style = if (dark) {
                    SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
                } else {
                    SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT)
                }
                enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
            }
            RobitTheme { App() }
        }
    }
}

@Composable
fun App() {
    val ctx = LocalContext.current
    val view = LocalView.current
    val prefs = remember { ModulePrefs(ctx) }
    val estimator = remember { ChargeEstimator() }
    remember { Haptics.enabled = prefs.haptics; true }

    var tab by rememberSaveable { mutableStateOf(0) }
    var page by rememberSaveable { mutableStateOf(0) }
    var snap by remember { mutableStateOf(BatteryReader.read(ctx)) }
    var eta by remember { mutableStateOf<Int?>(null) }
    var checks by remember { mutableStateOf(Checks(true, null, null, WallpaperStore.hasAccess())) }

    var update by remember { mutableStateOf(UpdateChecker.available(ctx, prefs)) }
    var dismissedUpdate by remember { mutableStateOf(prefs.updateDismissed) }
    LaunchedEffect(Unit) {
        UpdateChecker.refresh(ctx, prefs) { update = UpdateChecker.available(ctx, prefs) }
    }

    var steps by remember { mutableStateOf<StepReading?>(null) }
    val stepSensor = remember { StepSensor(ctx) }
    DisposableEffect(Unit) { onDispose { stepSensor.stop() } }

    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    val stepsPermLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {

        stepSensor.start()
        RobitService.sync(ctx)
    }
    val askStepPermissions: () -> Unit = {
        val missing = Steps.missingPermissions(ctx)
        if (missing.isNotEmpty()) {
            try { stepsPermLauncher.launch(missing) } catch (e: Throwable) { CrashLog.append(ctx, "stepsPermission", e) }
        }
    }

    var healthRev by remember { mutableIntStateOf(0) }
    val healthLauncher = rememberLauncherForActivityResult(PermissionController.createRequestPermissionResultContract()) {
        healthRev++
        RobitService.sync(ctx)
    }
    val askHealthPermission: () -> Unit = {
        try {
            healthLauncher.launch(HealthSteps.permissions())
        } catch (e: Throwable) {
            CrashLog.append(ctx, "healthPermission", e)
        }
    }
    val connPermLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        RobitService.sync(ctx)
    }
    val askConnPermissions: () -> Unit = {
        val missing = ConnectivityMonitor.missingPermissions(ctx)
        if (missing.isNotEmpty()) {
            try { connPermLauncher.launch(missing) } catch (e: Throwable) { CrashLog.append(ctx, "connPermission", e) }
        }
    }

    BackHandler(enabled = tab == 0 && page != 0) { page = 0 }

    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            permLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        RobitService.sync(ctx)

        var focus: Boolean? = null
        var n = 0
        while (true) {
            val s = BatteryReader.read(ctx)
            snap = s
            if (!s.charging) estimator.reset()
            eta = estimator.etaMinutes(s)

            stepSensor.start()
            steps = withContext(Dispatchers.IO) { Steps.read(ctx) }

            if (n % 5 == 0) {
                focus = if (RobitNotifications.isXiaomiFamily()) {
                    withContext(Dispatchers.IO) { IslandSupport.status(ctx).focusPermission }
                } else null
            }
            val focusNow = focus
            checks = withContext(Dispatchers.IO) {
                Checks(
                    notifications = IslandSupport.notificationsEnabled(ctx, !RobitNotifications.useHyper(prefs)),
                    autostart = IslandSupport.autostartEnabled(ctx),
                    focus = focusNow,
                    wallpaper = WallpaperStore.hasAccess()
                )
            }
            n++
            delay(4000)
        }
    }

    val onTab: (Int) -> Unit = { i ->
        if (tab != i) Haptics.tick(view)
        if (i == 0 && tab == 0) page = 0
        tab = i
    }
    val glass = isGlass()
    val backdrop = if (glass) rememberLayerBackdrop() else null
    val keySettings = 11
    val keyAbout = 102
    val screenKey = when (tab) {
        1 -> keySettings
        2 -> keyAbout
        else -> page
    }
    val selectedTab = when (screenKey) {
        keySettings -> 1
        keyAbout -> 2
        else -> 0 // Modul & semua halaman detail modul (1..8, 9, 10, 12..16)
    }
    CompositionLocalProvider(LocalMiuixBackdrop provides backdrop) {
    Box(Modifier.fillMaxSize()) {
    Scaffold(
        bottomBar = { if (!glass) AppTabBar(selected = selectedTab, onSelect = onTab) }
    ) { pad ->
        val screenModifier = Modifier
            .padding(pad)
            .let {
                if (backdrop != null) it.layerBackdrop(backdrop)
                else it
            }
        val renderScreen: @Composable (Int) -> Unit = { key ->
            when (key) {
                0 -> ModulesScreen(
                    s = snap,
                    steps = steps,
                    prefs = prefs,
                    onChanged = { RobitService.sync(ctx) },
                    onStepsToggled = { on ->
                        if (on) askStepPermissions()
                        RobitService.sync(ctx)
                    },
                    onMatchToggled = { RobitService.sync(ctx) },
                    onWeatherToggled = { RobitService.sync(ctx) },
                    onConnToggled = { on ->
                        if (on && prefs.connShowNames) askConnPermissions()
                        RobitService.sync(ctx)
                    },
                    onOpen = { page = it }
                )
                1 -> ChargingPage(
                    s = snap,
                    eta = eta,
                    prefs = prefs,
                    onBack = { page = 0 },
                    onChanged = { RobitService.sync(ctx) }
                )
                2 -> TempPage(
                    s = snap,
                    prefs = prefs,
                    onBack = { page = 0 },
                    onChanged = { RobitService.sync(ctx) }
                )
                3 -> StepsPage(
                    steps = steps,
                    prefs = prefs,
                    onBack = { page = 0 },
                    onChanged = { RobitService.sync(ctx) },
                    onAllow = askStepPermissions,
                    onAllowHealth = askHealthPermission,
                    permRev = healthRev
                )
                6 -> WeatherPage(
                    prefs = prefs,
                    onBack = { page = 0 },
                    onChanged = { RobitService.sync(ctx) }
                )
                5 -> MatchPage(
                    prefs = prefs,
                    onBack = { page = 0 },
                    onChanged = { RobitService.sync(ctx) }
                )
                4 -> ConnectivityPage(
                    prefs = prefs,
                    onBack = { page = 0 },
                    onChanged = { RobitService.sync(ctx) },
                    onAllow = askConnPermissions
                )
                8 -> CallsPage(
                    prefs = prefs,
                    onBack = { page = 0 },
                    onChanged = { RobitService.sync(ctx) }
                )
                7 -> PinnedPage(
                    prefs = prefs,
                    onBack = { page = 0 },
                    onChanged = { RobitService.sync(ctx) }
                )
                9 -> com.robit.id.ui.LockIslandPage(
                    prefs = prefs,
                    onBack = { page = 0 },
                    onChanged = { RobitService.sync(ctx) }
                )
                10 -> com.robit.id.ui.PrivacyPage(
                    prefs = prefs,
                    onBack = { page = 0 },
                    onChanged = { RobitService.sync(ctx) }
                )
                12 -> com.robit.id.ui.DownloadsPage(
                    prefs = prefs,
                    onBack = { page = 0 },
                    onChanged = { RobitService.sync(ctx) }
                )
                13 -> com.robit.id.ui.MirrorPage(
                    prefs = prefs,
                    onBack = { page = 0 },
                    onChanged = { RobitService.sync(ctx) }
                )
                14 -> com.robit.id.ui.TimerPage(
                    prefs = prefs,
                    onBack = { page = 0 },
                    onChanged = { RobitService.sync(ctx) }
                )
                15 -> com.robit.id.ui.MapsNavPage(
                    prefs = prefs,
                    onBack = { page = 0 },
                    onChanged = { RobitService.sync(ctx) }
                )
                16 -> com.robit.id.ui.PrayerPage(
                    prefs = prefs,
                    onBack = { page = 0 },
                    onChanged = { RobitService.sync(ctx) }
                )
                17 -> com.robit.id.ui.LyricsPage(
                    prefs = prefs,
                    onBack = { page = 0 },
                    onChanged = { RobitService.sync(ctx) }
                )
                keySettings -> SettingsScreen(checks = checks, prefs = prefs, onIconChanged = { }, onModeChanged = { RobitService.sync(ctx) })
                keyAbout -> AboutScreen()
                else -> AboutScreen()
            }
        }
        CompositionLocalProvider(LocalOpenModule provides { target -> tab = 0; page = target }) {
            Crossfade(targetState = screenKey, modifier = screenModifier, label = "screen") { key -> renderScreen(key) }
        }
    }
    if (glass) {
        Box(modifier = Modifier.align(androidx.compose.ui.Alignment.BottomCenter)) {
            AppTabBar(selected = selectedTab, onSelect = onTab)
        }
    }
    val setupMode = SetupState.mode
    var lastSetupMode by remember { mutableStateOf(setupMode ?: SetupMode.FULL) }
    LaunchedEffect(setupMode) { if (setupMode != null) lastSetupMode = setupMode }
    AnimatedVisibility(
        visible = setupMode != null,
        enter = fadeIn(tween(650)) + scaleIn(tween(650), initialScale = 0.94f),
        exit = fadeOut(tween(550)) + scaleOut(tween(550), targetScale = 1.06f)
    ) {
        val info = remember { appVersionInfo(ctx) }
        SetupFlow(mode = lastSetupMode, prefs = prefs, versionName = info.second) {
            prefs.setupDoneVersion = info.first
            SetupState.mode = null
        }
    }
    val dim by animateFloatAsState(if (UiDim.count > 0) 0.55f else 0f, label = "dim")
    if (dim > 0.001f) {
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = dim)))
    }
    val pendingUpdate = update
    val dlState by UpdateChecker.downloadState.collectAsState()
    if (pendingUpdate != null && setupMode == null && (dismissedUpdate != pendingUpdate.version || dlState is UpdateDownloadState.Downloading || dlState is UpdateDownloadState.Ready)) {
        val later: () -> Unit = {
            prefs.updateDismissed = pendingUpdate.version
            dismissedUpdate = pendingUpdate.version
            if (dlState is UpdateDownloadState.Error) UpdateChecker.resetDownloadState()
        }
        val activeDl = dlState
        val dialogTitle = when (activeDl) {
            is UpdateDownloadState.Downloading -> "Mengunduh v${activeDl.version}"
            is UpdateDownloadState.Ready -> "Siap dipasang"
            is UpdateDownloadState.Error -> "Gagal mengunduh"
            else -> "Update tersedia"
        }
        val dialogMsg = when (activeDl) {
            is UpdateDownloadState.Downloading -> if (activeDl.progress >= 0) "Mengunduh pembaruan langsung di aplikasi (${activeDl.progress}%)..." else "Mengunduh pembaruan langsung di aplikasi..."
            is UpdateDownloadState.Ready -> "ROBIT v${activeDl.version} selesai diunduh. Ketuk Instal untuk memasang."
            is UpdateDownloadState.Error -> activeDl.message
            else -> "ROBIT v${pendingUpdate.version} tersedia (versi saat ini v${UpdateChecker.currentVersion(ctx)}). Unduh & instal langsung di aplikasi."
        }
        val confirmLabel = when (activeDl) {
            is UpdateDownloadState.Downloading -> null
            is UpdateDownloadState.Ready -> "Instal"
            is UpdateDownloadState.Error -> "Coba lagi"
            else -> "Update"
        }
        RobitDialog(
            title = dialogTitle,
            message = dialogMsg,
            cancelText = if (activeDl is UpdateDownloadState.Downloading) "Sembunyikan" else "Nanti",
            confirmText = confirmLabel,
            onCancel = later,
            onConfirm = {
                when (activeDl) {
                    is UpdateDownloadState.Ready -> UpdateChecker.installApk(ctx, activeDl.file)
                    else -> UpdateChecker.startDownloadAndInstall(ctx, pendingUpdate)
                }
            },
            body = if (activeDl is UpdateDownloadState.Downloading) {
                {
                    if (activeDl.progress >= 0) {
                        LinearProgressIndicator(
                            progress = { activeDl.progress / 100f },
                            modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
                        )
                    } else {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
                    }
                }
            } else null
        )
    }
    DialogLayer()
    }
    }
}
