package com.robit.id.data

import android.content.Context
import android.content.SharedPreferences
import kotlin.properties.ReadWriteProperty
import kotlin.reflect.KProperty

class ModulePrefs(ctx: Context) {
    private val sp: SharedPreferences =
        ctx.applicationContext.getSharedPreferences("robit_prefs", Context.MODE_PRIVATE)

    private fun bool(key: String, def: Boolean) = object : ReadWriteProperty<Any?, Boolean> {
        override fun getValue(thisRef: Any?, property: KProperty<*>): Boolean = sp.getBoolean(key, def)
        override fun setValue(thisRef: Any?, property: KProperty<*>, value: Boolean) {
            sp.edit().putBoolean(key, value).apply()
        }
    }

    private fun str(key: String, def: String) = object : ReadWriteProperty<Any?, String> {
        override fun getValue(thisRef: Any?, property: KProperty<*>): String = sp.getString(key, def) ?: def
        override fun setValue(thisRef: Any?, property: KProperty<*>, value: String) {
            sp.edit().putString(key, value).apply()
        }
    }

    private fun int(key: String, def: Int) = object : ReadWriteProperty<Any?, Int> {
        override fun getValue(thisRef: Any?, property: KProperty<*>): Int = sp.getInt(key, def)
        override fun setValue(thisRef: Any?, property: KProperty<*>, value: Int) {
            sp.edit().putInt(key, value).apply()
        }
    }

    private fun long(key: String, def: Long) = object : ReadWriteProperty<Any?, Long> {
        override fun getValue(thisRef: Any?, property: KProperty<*>): Long = sp.getLong(key, def)
        override fun setValue(thisRef: Any?, property: KProperty<*>, value: Long) {
            sp.edit().putLong(key, value).apply()
        }
    }

    private fun float(key: String, def: Float) = object : ReadWriteProperty<Any?, Float> {
        override fun getValue(thisRef: Any?, property: KProperty<*>): Float = sp.getFloat(key, def)
        override fun setValue(thisRef: Any?, property: KProperty<*>, value: Float) {
            sp.edit().putFloat(key, value).apply()
        }
    }

    var chargingEnabled: Boolean by bool("chargingEnabled", true)
    var chgShowWatts: Boolean by bool("chgShowWatts", true)
    var chgShowPercent: Boolean by bool("chgShowPercent", true)
    var chgShowClock: Boolean by bool("chgShowClock", true)
    var chgShowRemaining: Boolean by bool("chgShowRemaining", true)
    var chgShowBar: Boolean by bool("chgShowBar", true)
    var chgShowIcon: Boolean by bool("chgShowIcon", true)
    var chgShowRing: Boolean by bool("chgShowRing", true)
    var chgBarColor: String by str("chgBarColor", "#34C759")
    var chgPopOnPlug: Boolean by bool("chgPopOnPlug", true)

    var haptics: Boolean by bool("haptics", true)
    var devMode: Boolean by bool("devMode", false)
    var language: String by str("language", "system")
    var setupDoneVersion: Int by int("setupDoneVersion", 0)
    var termsAccepted: Boolean by bool("termsAccepted", false)
    var termsCode: String by str("termsCode", "")
    var alertsEnabled: Boolean by bool("alertsEnabled", true)
    var alertRadiusKm: Int by int("alertRadiusKm", 300)
    var alertMinLevel: Int by int("alertMinLevel", 1)

    var chgPadAuto: Boolean by bool("chgPadAuto", true)
    var chgPadLen: Int by int("chgPadLen", 14)
    var tempPadAuto: Boolean by bool("tempPadAuto", true)
    var tempPadLen: Int by int("tempPadLen", 14)
    var stepPadAuto: Boolean by bool("stepPadAuto", true)
    var stepPadLen: Int by int("stepPadLen", 14)
    var connPadAuto: Boolean by bool("connPadAuto", true)
    var connPadLen: Int by int("connPadLen", 14)
    var matchPadAuto: Boolean by bool("matchPadAuto", true)
    var matchPadLen: Int by int("matchPadLen", 14)
    var weatherPadAuto: Boolean by bool("weatherPadAuto", true)
    var weatherPadLen: Int by int("weatherPadLen", 14)

    var tempEnabled: Boolean by bool("tempEnabled", true)
    var tempMerge: Boolean by bool("tempMerge", true)
    var tempUseF: Boolean by bool("tempUseF", false)
    var tempShowLabel: Boolean by bool("tempShowLabel", true)
    var tempColorFollows: Boolean by bool("tempColorFollows", true)
    var tempShowIcon: Boolean by bool("tempShowIcon", true)
    var tempOnlyCharging: Boolean by bool("tempOnlyCharging", true)

    var stepsEnabled: Boolean by bool("stepsEnabled", false)
    var stepGoal: Int by int("stepGoal", 10000)
    var stepShowIcon: Boolean by bool("stepShowIcon", true)
    var stepShowRing: Boolean by bool("stepShowRing", true)
    var stepShowBar: Boolean by bool("stepShowBar", true)
    var stepShowPercent: Boolean by bool("stepShowPercent", true)
    var stepAlways: Boolean by bool("stepAlways", true)
    var stepPopOnGoal: Boolean by bool("stepPopOnGoal", true)
    var stepColor: String by str("stepColor", "#FF9500")
    var stepTaxi: Boolean by bool("stepTaxi", true)
    var stepSource: String by str("stepSource", "auto")
    var themeMode: String by str("themeMode", "system")
    var uiStyle: String by str("uiStyle", "m3") // "m3" | "glass"
    var weatherMode: String by str("weatherMode", "always")
    var weatherHour: Int by int("weatherHour", 7)
    var weatherMinute: Int by int("weatherMinute", 0)
    var weatherEndHour: Int by int("weatherEndHour", 22)
    var weatherEndMinute: Int by int("weatherEndMinute", 0)
    var weatherEveryHours: Int by int("weatherEveryHours", 2)
    var weatherLastCat: String by str("weatherLastCat", "")
    var weatherLastShownAt: String by str("weatherLastShownAt", "")
    var shizukuWorkaround: Boolean by bool("shizukuWorkaround", false)
    var xmsfPending: Boolean by bool("xmsfPending", false)
    var xmsfUnsupported: Boolean by bool("xmsfUnsupported", false)
    var xmsfMethod: Int by int("xmsfMethod", 0)
    var weatherDuration: Int by int("weatherDuration", 15)
    var weatherShowCondition: Boolean by bool("weatherShowCondition", true)
    var weatherShowFeels: Boolean by bool("weatherShowFeels", false)
    var weatherShowRange: Boolean by bool("weatherShowRange", true)
    var weatherShowHumidity: Boolean by bool("weatherShowHumidity", false)
    var weatherShowWind: Boolean by bool("weatherShowWind", false)
    var weatherShowCity: Boolean by bool("weatherShowCity", true)

    var weatherEnabled: Boolean by bool("weatherEnabled", false)
    var weatherSource: String
        get() = sp.getString("weatherSource", "openmeteo").let { if (it == null || it == "system") "openmeteo" else it }
        set(value) {
            sp.edit().putString("weatherSource", value).apply()
        }
    var matchSource: String by str("matchSource", "auto")
    var matchApiKey: String by str("matchApiKey", "")
    var matchFdKey: String by str("matchFdKey", "")
    var weatherKeyAccu: String by str("weatherKeyAccu", "")
    var weatherKeyOwm: String by str("weatherKeyOwm", "")
    var weatherKeyWapi: String by str("weatherKeyWapi", "")
    var weatherCity: String by str("weatherCity", "")
    var weatherLat: String by str("weatherLat", "")
    var weatherLon: String by str("weatherLon", "")

    var matchEnabled: Boolean by bool("matchEnabled", false)
    var matchBrowse: String by str("matchBrowse", "")
    var matchLeagueName: String by str("matchLeagueName", "")
    var matchKickoff: String by str("matchKickoff", "")
    var matchId: String by str("matchId", "")
    var matchLabel: String by str("matchLabel", "")

    var islandMode: String by str("islandMode", "auto")

    var callEnabled: Boolean by bool("callEnabled", false)
    var callButtons: Boolean by bool("callButtons", true)
    var callPhoneApp: Boolean by bool("callPhoneApp", false)
    var callOffApps: String by str("callOffApps", "")
    var callColorAnswer: String by str("callColorAnswer", "#22C841")
    var callColorEnd: String by str("callColorEnd", "#FF3B30")
    var callColorSpeaker: String by str("callColorSpeaker", "#3A3F52")
    var callColorSpeakerOn: String by str("callColorSpeakerOn", "#0A84FF")
    var callTextIncoming: String by str("callTextIncoming", "")
    var callTextOutgoing: String by str("callTextOutgoing", "")
    var callShowAvatar: Boolean by bool("callShowAvatar", false)
    var callPlaceholderMode: Int by int("callPlaceholderMode", 0)
    var callPlaceholderColor: String by str("callPlaceholderColor", "#4C5C7A")

    fun callAppOffSet(): Set<String> = callOffApps.split(',').filter { it.isNotBlank() }.toSet()

    fun callAppAllowed(pkg: String): Boolean = pkg !in callAppOffSet()

    fun setCallApp(pkg: String, on: Boolean) {
        val set = callAppOffSet().toMutableSet()
        if (on) set.remove(pkg) else set.add(pkg)
        callOffApps = set.joinToString(",")
    }

    var pinnedEnabled: Boolean by bool("pinnedEnabled", false)
    var pinnedShowIcon: Boolean by bool("pinnedShowIcon", true)
    var pinnedShowText: Boolean by bool("pinnedShowText", false)
    var pinnedTextSide: Int
        get() = if (sp.contains("pinnedTextSide")) sp.getInt("pinnedTextSide", 1) else if (sp.getBoolean("pinnedTextLeft", false)) 0 else 1
        set(value) {
            sp.edit().putInt("pinnedTextSide", value).apply()
        }
    var pinnedText: String by str("pinnedText", "")
    var pinnedText2: String by str("pinnedText2", "")
    var pinnedColor: String by str("pinnedColor", "#000000")
    var pinnedPadAuto: Boolean by bool("pinnedPadAuto", true)
    var pinnedPadLen: Int by int("pinnedPadLen", 14)
    var pinnedIconColor: String by str("pinnedIconColor", "")
    var pinnedIconCustom: Boolean by bool("pinnedIconCustom", false)
    var pinnedAction1: String by str("pinnedAction1", "pomodoro_25m")
    var pinnedAction2: String by str("pinnedAction2", "torch")
    var pinnedAction3: String by str("pinnedAction3", "ringer")
    var pinnedInfoMode: String by str("pinnedInfoMode", "custom") // "custom" | "prayer" | "battery" | "music"
    var lyricsEnabled: Boolean by bool("lyricsEnabled", false)

    var updateCheck: Boolean by bool("updateCheck", true)
    var updateIsland: Boolean by bool("updateIsland", true)
    var updateCheckedAt: Long by long("updateCheckedAt", 0L)
    var updateVersion: String by str("updateVersion", "")
    var updateUrl: String by str("updateUrl", "")
    var updateApkUrl: String by str("updateApkUrl", "")
    var updateNotes: String by str("updateNotes", "")
    var updateIslandShown: String by str("updateIslandShown", "")
    var updateDismissed: String by str("updateDismissed", "")

    var connEnabled: Boolean by bool("connEnabled", false)
    var connWifi: Boolean by bool("connWifi", true)
    var connBluetooth: Boolean by bool("connBluetooth", true)
    var connAirplane: Boolean by bool("connAirplane", true)
    var connHotspot: Boolean by bool("connHotspot", true)
    var connShowNames: Boolean by bool("connShowNames", true)
    var connSeconds: Int by int("connSeconds", 4)

    // v1.3.0-equivalent sub-modules & modules
    var lockIslandEnabled: Boolean by bool("lockIslandEnabled", false)
    var privacyEnabled: Boolean by bool("privacyEnabled", false)
    var downloadsEnabled: Boolean by bool("downloadsEnabled", false)
    var mirrorEnabled: Boolean by bool("mirrorEnabled", false)
    var mirrorIconOnly: Boolean by bool("mirrorIconOnly", false)

    // Daily Island features
    var keepHotspotIslandWhileConnected: Boolean by bool("keepHotspotIslandWhileConnected", true)
    var hideIslandOnLockScreen: Boolean by bool("hideIslandOnLockScreen", true)
    var chargingAdvancedEnabled: Boolean by bool("chargingAdvancedEnabled", true)
    var chargingAutoShowSec: Int by int("chargingAutoShowSec", 6)
    var timerEnabled: Boolean by bool("timerEnabled", true)
    var timerPomodoroFocusMin: Int by int("timerPomodoroFocusMin", 25)
    var timerPomodoroBreakMin: Int by int("timerPomodoroBreakMin", 5)
    var mapsNavEnabled: Boolean by bool("mapsNavEnabled", false)
    var prayerEnabled: Boolean by bool("prayerEnabled", false)
    var prayerCity: String by str("prayerCity", "Jakarta")
    var prayerLat: Float by float("prayerLat", -6.2088f)
    var prayerLon: Float by float("prayerLon", 106.8456f)
    var prayerRemindMin: Int by int("prayerRemindMin", 15)

    // Tepi-style custom overlay capsule preferences
    var tepiEnabled: Boolean by bool("tepiEnabled", false)
    var tepiOffsetX: Float by float("tepiOffsetX", 0f)
    var tepiOffsetY: Float by float("tepiOffsetY", 10f)
    var tepiIdleWidth: Float by float("tepiIdleWidth", 86f)
    var tepiIdleHeight: Float by float("tepiIdleHeight", 26f)
    var tepiCompactWidth: Float by float("tepiCompactWidth", 196f)
    var tepiCompactHeight: Float by float("tepiCompactHeight", 34f)
    var tepiExpandedWidth: Float by float("tepiExpandedWidth", 336f)
    var tepiCornerRadius: Float by float("tepiCornerRadius", 28f)
    var tepiOpacity: Float by float("tepiOpacity", 0.96f)
    var tepiShowMedia: Boolean by bool("tepiShowMedia", true)
    var tepiShowVisualizer: Boolean by bool("tepiShowVisualizer", true)
    var tepiShowNotifications: Boolean by bool("tepiShowNotifications", true)
    var tepiShowSystemEvents: Boolean by bool("tepiShowSystemEvents", true)
    var tepiShowIdleEyes: Boolean by bool("tepiShowIdleEyes", true)
    var tepiQuickTranslate: Boolean by bool("tepiQuickTranslate", true)
    var tepiBankProtect: Boolean by bool("tepiBankProtect", true)
    var tepiHideLandscape: Boolean by bool("tepiHideLandscape", false)
    var tepiHideFullscreen: Boolean by bool("tepiHideFullscreen", true)
    var tepiAlwaysVisible: Boolean by bool("tepiAlwaysVisible", true)
    var tepiMaterial: String by str("tepiMaterial", "liquid") // "solid" | "liquid" | "frost"
    var tepiTheme: String by str("tepiTheme", "dark") // "dark" | "light" | "system"
    var tepiAccentMode: String by str("tepiAccentMode", "robit") // "robit" | "album" | "mono"
    var tepiShowOtp: Boolean by bool("tepiShowOtp", true)
    var tepiLyricsOnline: Boolean by bool("tepiLyricsOnline", true)
    var tepiLockLyricsEnabled: Boolean by bool("tepiLockLyricsEnabled", false)
    var tepiLockLyricsSizeSp: Float by float("tepiLockLyricsSizeSp", 24f)
    var tepiLockLyricsPos: String by str("tepiLockLyricsPos", "bottom") // "top" | "middle" | "bottom"
    var tepiShelfEnabled: Boolean by bool("tepiShelfEnabled", true)
    var tepiDesktopEnabled: Boolean by bool("tepiDesktopEnabled", false)
    var tepiDesktopHost: String by str("tepiDesktopHost", "")
    var tepiDesktopPort: Int by int("tepiDesktopPort", 47890)
    var tepiDesktopCode: String by str("tepiDesktopCode", "")
    var tepiDesktopFwdOtp: Boolean by bool("tepiDesktopFwdOtp", true)
    var tepiDesktopFwdNotif: Boolean by bool("tepiDesktopFwdNotif", true)
    var tepiDesktopFwdFiles: Boolean by bool("tepiDesktopFwdFiles", true)
    var tepiTourDone: Boolean by bool("tepiTourDone", false)
    var tepiBankPaused: Boolean by bool("tepiBankPaused", false)

    fun tepiActive(): Boolean = tepiEnabled && islandMode != "tepi"

    fun resetTepiCalibration() {
        tepiOffsetX = 0f
        tepiOffsetY = 10f
        tepiIdleWidth = 86f
        tepiIdleHeight = 26f
        tepiCompactWidth = 196f
        tepiCompactHeight = 34f
        tepiExpandedWidth = 336f
        tepiCornerRadius = 28f
        tepiOpacity = 0.96f
    }

    fun weatherKey(source: String): String = when (source) {
        "accuweather" -> weatherKeyAccu
        "openweather" -> weatherKeyOwm
        "weatherapi" -> weatherKeyWapi
        else -> ""
    }

    fun setWeatherKey(source: String, value: String) {
        when (source) {
            "accuweather" -> weatherKeyAccu = value
            "openweather" -> weatherKeyOwm = value
            "weatherapi" -> weatherKeyWapi = value
        }
    }
}
