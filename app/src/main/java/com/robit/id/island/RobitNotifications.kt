package com.robit.id.island

import android.graphics.Paint
import android.graphics.PorterDuffColorFilter
import android.graphics.PorterDuff
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import com.robit.id.weather.WeatherCodes
import com.robit.id.weather.Weather
import kotlin.math.roundToInt
import org.json.JSONArray
import com.robit.id.call.CallActionReceiver
import com.robit.id.call.CallAudio
import com.robit.id.call.CallInfo
import com.robit.id.call.CallState
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.drawable.Icon
import android.os.Build
import android.os.Bundle
import com.robit.id.MainActivity
import com.robit.id.R
import com.robit.id.battery.BatterySnapshot
import com.robit.id.match.MatchInfo
import com.robit.id.match.MatchLogos
import com.robit.id.battery.ThermalState
import com.robit.id.data.ModulePrefs
import com.robit.id.i18n.Lang
import com.robit.id.i18n.tr
import com.robit.id.weather.WeatherAlert
import org.json.JSONObject

object RobitNotifications {
    const val CH_SERVICE = "robit_service"
    const val CH_LIVE = "robit_live"
    const val CH_LIVEUPDATE = "robit_liveupdate"
    const val ID_SERVICE = 1
    const val ID_CHARGING = 1001
    const val ID_TEMP = 1002
    const val ID_STEPS = 1003
    const val ID_CONN = 1004
    const val ID_MATCH = 1005
    const val ID_UPDATE = 1008
    const val ID_PINNED = 1009
    const val ID_CALL = 1010
    const val ID_MIRROR = 1011
    const val ID_PRIVACY = 1012
    const val ID_LOCK = 1013
    const val ID_DOWNLOAD = 1014
    const val ID_TIMER = 1015
    const val ID_MAPS = 1016
    const val ID_PRAYER = 1017
    const val ID_HOTSPOT = 1018
    const val ID_LYRICS = 1019

    private const val PIC_BOLT = "miui.focus.pic_bolt"
    private const val PIC_THERMO = "miui.focus.pic_thermo"
    private const val PIC_WALK = "miui.focus.pic_walk"
    private const val PIC_BLANK = "miui.focus.pic_blank"
    private const val PIC_APP = "miui.focus.pic_app"
    private const val PIC_CALL = "miui.focus.pic_call"
    private const val PIC_AVATAR = "miui.focus.pic_avatar"
    private const val PIC_CALL_WHITE = "miui.focus.pic_call_white"
    private const val PIC_CALL_END = "miui.focus.pic_call_end"
    private const val PIC_SPEAKER = "miui.focus.pic_speaker"
    private const val ACTION_CALL_A = "miui.focus.action_call_a"
    private const val ACTION_CALL_B = "miui.focus.action_call_b"
    private const val PIC_PIN_1 = "miui.focus.pic_pin_1"
    private const val PIC_PIN_2 = "miui.focus.pic_pin_2"
    private const val PIC_PIN_3 = "miui.focus.pic_pin_3"
    private const val ACTION_PIN_1 = "miui.focus.action_pin_1"
    private const val ACTION_PIN_2 = "miui.focus.action_pin_2"
    private const val ACTION_PIN_3 = "miui.focus.action_pin_3"
    private const val PIC_FLAG = "miui.focus.pic_flag"
    private const val PIC_CONN = "miui.focus.pic_conn"
    private const val PIC_HOME = "miui.focus.pic_home"
    private const val PIC_AWAY = "miui.focus.pic_away"
    private const val PIC_PAIR = "miui.focus.pic_pair"
    const val PIC_HOTSPOT = "miui.focus.pic_hotspot"
    const val PIC_LOCK = "miui.focus.pic_lock"
    const val PIC_PRIVACY = "miui.focus.pic_privacy"
    const val PIC_DOWNLOAD = "miui.focus.pic_download"
    const val PIC_MIRROR = "miui.focus.pic_mirror"
    const val PIC_TIMER = "miui.focus.pic_timer"
    const val PIC_MAPS = "miui.focus.pic_maps"
    const val PIC_PRAYER = "miui.focus.pic_prayer"
    const val PIC_LYRICS = "miui.focus.pic_lyrics"
    private const val WHITE = "#FFFFFF"

    private val blank: Bitmap by lazy { Bitmap.createBitmap(48, 48, Bitmap.Config.ARGB_8888) }

    fun ensureChannels(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel(CH_SERVICE) == null) {
            val ch = NotificationChannel(CH_SERVICE, "Background service", NotificationManager.IMPORTANCE_LOW)
            ch.setShowBadge(false)
            nm.createNotificationChannel(ch)
        }
        if (nm.getNotificationChannel(CH_LIVEUPDATE) == null) {
            val ch = NotificationChannel(CH_LIVEUPDATE, "Live Update", NotificationManager.IMPORTANCE_DEFAULT)
            ch.setSound(null, null)
            ch.enableVibration(false)
            ch.setShowBadge(false)
            ch.lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            nm.createNotificationChannel(ch)
        }
        if (nm.getNotificationChannel(CH_LIVE) == null) {
            val ch = NotificationChannel(CH_LIVE, "Live island", NotificationManager.IMPORTANCE_HIGH)
            ch.setSound(null, null)
            ch.enableVibration(false)
            ch.setShowBadge(false)
            ch.lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            nm.createNotificationChannel(ch)
        }
    }

    internal fun openApp(ctx: Context): PendingIntent = PendingIntent.getActivity(
        ctx, 0, Intent(ctx, MainActivity::class.java),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    private fun pic(key: String) = JSONObject().put("type", 1).put("pic", key)

    private fun ring(progress: Int, color: String) = JSONObject()
        .put("progress", progress.coerceIn(0, 100))
        .put("colorReach", color)
        .put("colorUnReach", "#444444")

    private fun baseInfo(title: String, content: String, sub: String?, subColor: String): JSONObject {
        val b = JSONObject()
            .put("type", 2)
            .put("title", title.ifBlank { " " })
            .put("content", content.ifBlank { " " })
        if (!sub.isNullOrEmpty()) {
            b.put("subContent", sub)
            b.put("colorSubContent", subColor)
        }
        return b
    }

    private fun paramV2(
        business: String, ticker: String, tickerPic: String, aodTitle: String,
        island: JSONObject, base: JSONObject?, cardIcon: String?, progress: JSONObject?, expand: Boolean,
        hint: JSONObject? = null,
        canFloat: Boolean = expand,
        quiet: Boolean = false,
    ): JSONObject {
        if (!island.has("islandTimeout")) island.put("islandTimeout", 21_600)
        val v = JSONObject()
            .put("protocol", 3)
            .put("business", business)
            .put("islandFirstFloat", expand)
            .put("enableFloat", canFloat)
            .put("updatable", true)
            .put("isShowNotification", !quiet)
            .put("ticker", ticker)
            .put("tickerPic", tickerPic)
            .put("aodTitle", aodTitle)
            .put("aodPic", tickerPic)
            .put("param_island", island)
        if (base != null) v.put("baseInfo", base)
        if (quiet) {
            v.remove("aodTitle")
            v.remove("aodPic")
        }
        if (cardIcon != null) v.put("picInfo", JSONObject().put("type", 2).put("pic", cardIcon))
        if (progress != null) v.put("progressInfo", progress)
        if (hint != null) v.put("hintInfo", hint)
        return v
    }

    private fun smallIsland(icon: String?, ring: JSONObject?): JSONObject = when {
        icon != null && ring != null -> JSONObject().put(
            "combinePicInfo", JSONObject().put("picInfo", pic(icon)).put("progressInfo", ring)
        )
        icon != null -> JSONObject().put("picInfo", pic(icon))
        ring != null -> JSONObject().put(
            "combinePicInfo", JSONObject().put("picInfo", pic(PIC_BLANK)).put("progressInfo", ring)
        )
        else -> JSONObject().put("picInfo", pic(PIC_BLANK))
    }

    private fun hexOf(color: Int): String = String.format("#%06X", 0xFFFFFF and color)

    private fun baseBuilder(ctx: Context, smallIcon: Int, title: String, text: String): Notification.Builder =
        Notification.Builder(ctx, CH_LIVE)
            .setSmallIcon(smallIcon)
            .setContentTitle(tr(title))
            .setContentText(tr(text))
            .setContentIntent(openApp(ctx))
            .setOnlyAlertOnce(true)
            .setOngoing(true)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setCategory(Notification.CATEGORY_STATUS)

    fun serviceNotification(ctx: Context, p: ModulePrefs): Notification {
        ensureChannels(ctx)
        val on = ArrayList<String>()
        if (p.chargingEnabled) on.add(tr("Charging"))
        if (p.tempEnabled) on.add(tr("Temperature"))
        if (p.stepsEnabled) on.add(tr("Steps"))
        if (p.connEnabled) on.add(tr("Connectivity"))
        if (p.matchEnabled) on.add(tr("Matchday"))
        if (p.weatherEnabled) on.add(tr("Weather"))
        if (p.pinnedEnabled) on.add(tr("Pinned Island"))
        val text = if (on.isEmpty()) tr("No modules on") else on.joinToString(" + ")
        return Notification.Builder(ctx, CH_SERVICE)
            .setSmallIcon(R.drawable.ic_bolt)
            .setContentTitle(ctx.getString(R.string.app_name))
            .setContentText(text)
            .setContentIntent(openApp(ctx))
            .setOngoing(true)
            .setCategory(Notification.CATEGORY_SERVICE)
            .build()
    }

    fun chargingJson(
        ctx: Context, s: BatterySnapshot, eta: Int?, p: ModulePrefs, merged: Boolean, expand: Boolean
    ): String {
        val t = IslandText.charging(ctx, s, eta, p)
        val level = s.level.coerceIn(0, 100)
        val bar = p.chgBarColor
        val outline = if (merged && p.tempColorFollows) ThermalState.of(s.tempC).hex else bar

        val textInfo = JSONObject().put("title", t.title)
        if (t.subtitle.isNotEmpty()) textInfo.put("content", t.subtitle)

        val left = JSONObject().put("type", 1).put("textInfo", textInfo)
        if (p.chgShowIcon) {
            left.put("picInfo", pic(PIC_BOLT))
            if (p.chgShowRing) left.put("progressInfo", ring(level, bar))
        }
        val big = JSONObject().put("imageTextInfoLeft", left)
        if (merged) {
            val tt = IslandText.temperature(s, p)
            val right = JSONObject().put("type", 2).put("textInfo", JSONObject().put("title", tt.title))
            if (p.tempShowIcon) right.put("picInfo", pic(PIC_THERMO))
            big.put("imageTextInfoRight", right)
        }
        IslandPadding.apply(big, p.chgPadAuto, p.chgPadLen)

        val small = smallIsland(
            if (p.chgShowIcon) PIC_BOLT else null,
            if (p.chgShowRing || !p.chgShowIcon) ring(level, bar) else null
        )
        val island = JSONObject()
            .put("islandProperty", 1)
            .put("islandPriority", 1)
            .put("highlightColor", outline)
            .put("bigIslandArea", big)
            .put("smallIslandArea", small)

        val pop = expand && p.chgPopOnPlug
        val v2 = paramV2(
            business = "robit_charging", ticker = "Charging", tickerPic = PIC_BOLT, aodTitle = t.title,
            island = island,
            base = baseInfo(t.cardTitle, t.content, t.sub, bar),
            cardIcon = PIC_BOLT,
            progress = if (p.chgShowBar) JSONObject().put("progress", level).put("colorProgress", bar) else null,
            expand = pop
        )
        return localize(JSONObject().put("param_v2", v2).toString())
    }

    fun charging(
        ctx: Context, s: BatterySnapshot, eta: Int?, p: ModulePrefs, merged: Boolean, expand: Boolean
    ): Notification {
        ensureChannels(ctx)
        if (!useHyper(p)) return chargingLive(ctx, s, eta, p, merged)
        val t = IslandText.charging(ctx, s, eta, p)
        val bolt = IconStore.bolt(ctx)

        val pics = Bundle()
        pics.putParcelable(PIC_BOLT, Icon.createWithBitmap(bolt))
        pics.putParcelable(PIC_BLANK, Icon.createWithBitmap(blank))
        if (merged) pics.putParcelable(PIC_THERMO, Icon.createWithBitmap(thermoBitmap(ctx, s)))

        val n = baseBuilder(ctx, R.drawable.ic_bolt, t.title, t.subtitle)
            .setProgress(100, s.level.coerceIn(0, 100), false)
            .setLargeIcon(Icon.createWithBitmap(bolt))
            .addExtras(Bundle().apply { putBundle("miui.focus.pics", pics) })
            .build()
        n.extras.putString("miui.focus.param", chargingJson(ctx, s, eta, p, merged, expand))
        return n
    }

    fun chargingSignature(ctx: Context, s: BatterySnapshot, eta: Int?, p: ModulePrefs, merged: Boolean): String =
        chargingJson(ctx, s, eta, p, merged, false) + "|" + IconStore.stamp(ctx) + "|" + ThermalState.of(s.tempC).ordinal + "|" + p.islandMode

    fun temperatureJson(s: BatterySnapshot, p: ModulePrefs, expand: Boolean): String {
        val t = IslandText.temperature(s, p)
        val state = ThermalState.of(s.tempC)
        val outline = if (p.tempColorFollows) state.hex else WHITE

        val textInfo = JSONObject().put("title", t.title)
        if (t.subtitle.isNotEmpty()) textInfo.put("content", t.subtitle)
        val left = JSONObject().put("type", 1).put("textInfo", textInfo)
        if (p.tempShowIcon) left.put("picInfo", pic(PIC_THERMO))

        val big = JSONObject().put("imageTextInfoLeft", left)
        IslandPadding.apply(big, p.tempPadAuto, p.tempPadLen)
        val island = JSONObject()
            .put("islandProperty", 1)
            .put("islandPriority", 1)
            .put("highlightColor", outline)
            .put("bigIslandArea", big)
            .put("smallIslandArea", smallIsland(if (p.tempShowIcon) PIC_THERMO else null, null))

        val v2 = paramV2(
            business = "robit_temperature", ticker = "Temperature", tickerPic = PIC_THERMO, aodTitle = t.title,
            island = island,
            base = baseInfo(t.cardTitle, t.content, t.sub, state.hex),
            cardIcon = PIC_THERMO,
            progress = null,
            expand = expand
        )
        return localize(JSONObject().put("param_v2", v2).toString())
    }

    fun temperature(ctx: Context, s: BatterySnapshot, p: ModulePrefs, expand: Boolean): Notification {
        ensureChannels(ctx)
        if (!useHyper(p)) return temperatureLive(ctx, s, p)
        val t = IslandText.temperature(s, p)
        val thermo = thermoBitmap(ctx, s)
        val pics = Bundle()
        pics.putParcelable(PIC_THERMO, Icon.createWithBitmap(thermo))
        pics.putParcelable(PIC_BLANK, Icon.createWithBitmap(blank))

        val n = baseBuilder(ctx, R.drawable.ic_thermostat, t.title, t.content)
            .setLargeIcon(Icon.createWithBitmap(thermo))
            .addExtras(Bundle().apply { putBundle("miui.focus.pics", pics) })
            .build()
        n.extras.putString("miui.focus.param", temperatureJson(s, p, expand))
        return n
    }

    fun temperatureSignature(s: BatterySnapshot, p: ModulePrefs): String =
        temperatureJson(s, p, false) + "|" + ThermalState.of(s.tempC).ordinal + "|" + p.islandMode

    fun thermoBitmap(ctx: Context, s: BatterySnapshot): Bitmap {
        val base = Color.parseColor(ThermalState.of(s.tempC).hex)
        return IslandIcons.glyph(ctx, IslandIcons.Kind.THERMO, IslandIcons.lighten(base, 0.25f), base)
    }

    fun walkBitmap(ctx: Context, p: ModulePrefs): Bitmap {
        val base = Color.parseColor(p.stepColor)
        return IslandIcons.glyph(ctx, IslandIcons.Kind.WALK, IslandIcons.lighten(base, 0.25f), base)
    }

    private fun taxiBar(pct: Int, color: String) = JSONObject()
        .put("progress", pct.coerceIn(0, 100))
        .put("colorProgress", color)
        .put("colorProgressEnd", hexOf(IslandIcons.lighten(Color.parseColor(color), 0.35f)))
        .put("picForward", PIC_WALK)
        .put("picEnd", PIC_FLAG)

    fun flagBitmap(ctx: Context): Bitmap =
        IslandIcons.glyph(ctx, IslandIcons.Kind.FLAG, Color.parseColor("#D5D8DC"), Color.parseColor("#8E949B"))

    fun stepsJson(steps: Int, p: ModulePrefs, expand: Boolean): String {
        val goal = p.stepGoal.coerceAtLeast(1)
        val pct = (steps * 100L / goal).toInt().coerceIn(0, 100)
        val t = IslandText.steps(steps, goal, p)
        val color = p.stepColor

        val textInfo = JSONObject().put("title", t.title)
        if (t.subtitle.isNotEmpty()) textInfo.put("content", t.subtitle)
        val left = JSONObject().put("type", 1).put("textInfo", textInfo)
        if (p.stepShowIcon) {
            left.put("picInfo", pic(PIC_WALK))
            if (p.stepShowRing) left.put("progressInfo", ring(pct, color))
        }
        val big = JSONObject().put("imageTextInfoLeft", left)
        if (p.stepShowPercent) {
            big.put("imageTextInfoRight", JSONObject().put("type", 2).put("textInfo", JSONObject().put("title", "$pct%")))
        }
        IslandPadding.apply(big, p.stepPadAuto, p.stepPadLen)

        val island = JSONObject()
            .put("islandProperty", 1)
            .put("islandPriority", 1)
            .put("highlightColor", color)
            .put("bigIslandArea", big)
            .put(
                "smallIslandArea",
                smallIsland(
                    if (p.stepShowIcon) PIC_WALK else null,
                    if (p.stepShowRing || !p.stepShowIcon) ring(pct, color) else null
                )
            )

        val v2 = paramV2(
            business = "robit_steps", ticker = "Steps", tickerPic = PIC_WALK, aodTitle = t.title,
            island = island,
            base = baseInfo(t.cardTitle, t.content, t.sub, color),
            cardIcon = if (p.stepTaxi) null else PIC_WALK,
            progress = when {
                !p.stepShowBar -> null
                p.stepTaxi -> taxiBar(pct, color)
                else -> JSONObject().put("progress", pct).put("colorProgress", color)
            },
            expand = expand
        )
        return localize(JSONObject().put("param_v2", v2).toString())
    }

    fun steps(ctx: Context, steps: Int, p: ModulePrefs, expand: Boolean): Notification {
        ensureChannels(ctx)
        if (!useHyper(p)) return stepsLive(ctx, steps, p)
        val t = IslandText.steps(steps, p.stepGoal, p)
        val walk = walkBitmap(ctx, p)
        val pics = Bundle()
        pics.putParcelable(PIC_WALK, Icon.createWithBitmap(walk))
        pics.putParcelable(PIC_BLANK, Icon.createWithBitmap(blank))
        pics.putParcelable(PIC_FLAG, Icon.createWithBitmap(flagBitmap(ctx)))

        val n = baseBuilder(ctx, R.drawable.ic_directions_walk, t.cardTitle, t.content)
            .setLargeIcon(Icon.createWithBitmap(walk))
            .addExtras(Bundle().apply { putBundle("miui.focus.pics", pics) })
            .build()
        n.extras.putString("miui.focus.param", stepsJson(steps, p, expand))
        return n
    }

    fun stepsSignature(steps: Int, p: ModulePrefs): String = stepsJson(steps, p, false) + "|" + p.islandMode

    enum class ConnKind { WIFI, BLUETOOTH, AIRPLANE, HOTSPOT }

    fun connLabel(kind: ConnKind): String = when (kind) {
        ConnKind.WIFI -> "Wi-Fi"
        ConnKind.BLUETOOTH -> "Bluetooth"
        ConnKind.AIRPLANE -> "Airplane mode"
        ConnKind.HOTSPOT -> "Hotspot"
    }

    fun connName(kind: ConnKind, on: Boolean, detail: String?): String? =
        if (kind != ConnKind.AIRPLANE && on && !detail.isNullOrBlank()) detail else null

    fun connState(kind: ConnKind, on: Boolean, named: Boolean): String = when (kind) {
        ConnKind.WIFI -> if (!on) "Wi-Fi off" else if (named) "Wi-Fi connected" else "Wi-Fi on"
        ConnKind.BLUETOOTH -> if (!on) "Bluetooth off" else if (named) "Bluetooth connected" else "Bluetooth on"
        ConnKind.AIRPLANE -> if (on) "Airplane mode on" else "Airplane mode off"
        ConnKind.HOTSPOT -> if (on) "Hotspot on" else "Hotspot off"
    }

    fun connText(kind: ConnKind, on: Boolean, detail: String?): String =
        connState(kind, on, connName(kind, on, detail) != null)

    fun connAccent(kind: ConnKind, on: Boolean): String = when {
        !on -> "#9AA0A6"
        kind == ConnKind.HOTSPOT -> "#F59E0B"
        else -> "#3D8BFF"
    }

    private fun connKindIcon(kind: ConnKind, on: Boolean): IslandIcons.Kind = when (kind) {
        ConnKind.WIFI -> if (on) IslandIcons.Kind.WIFI_ON else IslandIcons.Kind.WIFI_OFF
        ConnKind.BLUETOOTH -> if (on) IslandIcons.Kind.BT_ON else IslandIcons.Kind.BT_OFF
        ConnKind.AIRPLANE -> if (on) IslandIcons.Kind.AIR_ON else IslandIcons.Kind.AIR_OFF
        ConnKind.HOTSPOT -> IslandIcons.Kind.HOTSPOT
    }

    private fun connRes(kind: ConnKind, on: Boolean): Int = when (kind) {
        ConnKind.WIFI -> if (on) R.drawable.ic_wifi_on else R.drawable.ic_wifi_off
        ConnKind.BLUETOOTH -> if (on) R.drawable.ic_bluetooth_on else R.drawable.ic_bluetooth_off
        ConnKind.AIRPLANE -> if (on) R.drawable.ic_airplane_on else R.drawable.ic_airplane_off
        ConnKind.HOTSPOT -> R.drawable.ic_hotspot
    }

    fun connBitmap(ctx: Context, kind: ConnKind, on: Boolean): Bitmap {
        val base = Color.parseColor(connAccent(kind, on))
        return IslandIcons.glyph(ctx, connKindIcon(kind, on), IslandIcons.lighten(base, 0.3f), base)
    }

    private fun connPicKey(kind: ConnKind): String =
        if (kind == ConnKind.HOTSPOT) PIC_HOTSPOT else PIC_CONN

    fun connectivityJson(kind: ConnKind, on: Boolean, detail: String?, p: ModulePrefs): String {
        val name = connName(kind, on, detail)
        val state = connState(kind, on, name != null)
        val accent = connAccent(kind, on)
        val picKey = connPicKey(kind)
        val left = JSONObject().put("type", 1)
            .put("picInfo", pic(picKey))
            .put("textInfo", JSONObject().put("title", state))
        val big = JSONObject().put("imageTextInfoLeft", left)
        if (name != null) {
            big.put(
                "imageTextInfoRight",
                JSONObject().put("type", 2).put("textInfo", JSONObject().put("title", name))
            )
        }
        IslandPadding.apply(big, p.connPadAuto, p.connPadLen)
        val island = JSONObject()
            .put("islandProperty", 1)
            .put("islandPriority", 2)
            .put("islandOrder", true)
            .put("highlightColor", accent)
            .put("bigIslandArea", big)
            .put("smallIslandArea", smallIsland(picKey, null))
        val v2 = paramV2(
            business = if (kind == ConnKind.HOTSPOT) "robit_hotspot" else "robit_connectivity",
            ticker = state, tickerPic = picKey, aodTitle = state,
            island = island,
            base = baseInfo(state, name ?: connLabel(kind), null, accent),
            cardIcon = picKey,
            progress = null,
            expand = false,
            quiet = false
        )
        return localize(JSONObject().put("param_v2", v2).toString())
    }

    fun connDurationMs(kind: ConnKind, on: Boolean, detail: String?, p: ModulePrefs): Long =
        maxOf(
            p.connSeconds.coerceIn(2, 10) * 1000L,
            IslandMarquee.totalMs(connectivityJson(kind, on, detail, p))
        )

    fun connectivity(
        ctx: Context,
        kind: ConnKind,
        on: Boolean,
        detail: String?,
        p: ModulePrefs,
        persistent: Boolean = false,
    ): Notification {
        ensureChannels(ctx)
        if (!useHyper(p)) return connectivityLive(ctx, kind, on, detail, p, persistent)
        val bmp = connBitmap(ctx, kind, on)
        val picKey = connPicKey(kind)
        val pics = Bundle()
        pics.putParcelable(picKey, Icon.createWithBitmap(bmp))
        pics.putParcelable(PIC_BLANK, Icon.createWithBitmap(blank))
        val name = connName(kind, on, detail)
        val builder = baseBuilder(ctx, connRes(kind, on), connState(kind, on, name != null), name ?: connLabel(kind))
            .setLargeIcon(Icon.createWithBitmap(bmp))
            .setOnlyAlertOnce(persistent)
            .setOngoing(persistent)
        if (!persistent) {
            builder.setTimeoutAfter(connDurationMs(kind, on, detail, p))
        }
        val n = builder
            .addExtras(Bundle().apply { putBundle("miui.focus.pics", pics) })
            .build()
        n.extras.putString("miui.focus.param", connectivityJson(kind, on, detail, p))
        return n
    }

    fun appIconBitmap(ctx: Context): Bitmap {
        IconStore.custom(ctx)?.let { return it }
        val size = 96
        val drawable = ctx.packageManager.getApplicationIcon(ctx.packageName)
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(bmp)
        drawable.setBounds(0, 0, size, size)
        drawable.draw(canvas)
        return bmp
    }

    private fun appPics(ctx: Context): Bundle {
        val pics = Bundle()
        pics.putParcelable(PIC_APP, Icon.createWithBitmap(appIconBitmap(ctx)))
        pics.putParcelable(PIC_BLANK, Icon.createWithBitmap(blank))
        return pics
    }

    fun updateLabel(version: String): String = "v" + version.removePrefix("v")

    fun updateJson(version: String): String {
        val label = updateLabel(version)
        val left = JSONObject().put("type", 1).put("picInfo", pic(PIC_APP))
        val right = JSONObject().put("type", 2).put("textInfo", JSONObject().put("title", label))
        val big = JSONObject().put("imageTextInfoLeft", left).put("imageTextInfoRight", right)
        val island = JSONObject()
            .put("islandProperty", 1)
            .put("islandPriority", 2)
            .put("highlightColor", "#3D8BFF")
            .put("bigIslandArea", big)
            .put("smallIslandArea", smallIsland(PIC_APP, null))
        val v2 = paramV2(
            business = "robit_update", ticker = "Update available", tickerPic = PIC_APP, aodTitle = label,
            island = island,
            base = baseInfo("Update available", "ROBIT $label", null, "#3D8BFF"),
            cardIcon = PIC_APP,
            progress = null,
            expand = true
        )
        return localize(JSONObject().put("param_v2", v2).toString())
    }

    fun update(ctx: Context, version: String, p: ModulePrefs): Notification {
        ensureChannels(ctx)
        if (!useHyper(p)) {
            return LiveUpdates.build(
                ctx, openApp(ctx), R.drawable.ic_download,
                title = "Update available", text = "ROBIT " + updateLabel(version),
                shortText = updateLabel(version), progress = null,
                accent = Color.parseColor("#3D8BFF"),
                timeoutMs = 10_000L,
                subText = "Update"
            )
        }
        val bmp = appIconBitmap(ctx)
        val n = baseBuilder(ctx, R.drawable.ic_download, "Update available", "ROBIT " + updateLabel(version))
            .setLargeIcon(Icon.createWithBitmap(bmp))
            .setTimeoutAfter(10_000L)
            .addExtras(Bundle().apply { putBundle("miui.focus.pics", appPics(ctx)) })
            .build()
        n.extras.putString("miui.focus.param", updateJson(version))
        return n
    }

    fun tinted(src: Bitmap, color: Int): Bitmap {
        val out = Bitmap.createBitmap(src.width, src.height, Bitmap.Config.ARGB_8888)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.colorFilter = PorterDuffColorFilter(color, PorterDuff.Mode.SRC_IN)
        android.graphics.Canvas(out).drawBitmap(src, 0f, 0f, paint)
        return out
    }

    fun pinnedBitmap(ctx: Context, p: ModulePrefs): Bitmap {
        val base = (if (p.pinnedIconCustom) PinnedIconStore.bitmap(ctx) else null) ?: appIconBitmap(ctx)
        val hex = p.pinnedIconColor.trim()
        if (!Regex("^#[0-9A-Fa-f]{6}$").matches(hex)) return base
        return tinted(base, Color.parseColor(hex))
    }

    private fun safeHex(value: String, fallback: String): String =
        if (Regex("^#[0-9A-Fa-f]{6}$").matches(value.trim())) value.trim() else fallback

    fun pinnedJson(p: ModulePrefs, ctx: Context? = null): String {
        val showIcon = p.pinnedShowIcon
        val icon = if (showIcon) PIC_APP else PIC_BLANK
        val side = p.pinnedTextSide
        val first = if (p.pinnedShowText) p.pinnedText.trim() else ""
        val second = if (p.pinnedShowText && side == 2) p.pinnedText2.trim() else ""
        fun textInfo(t: String) = JSONObject().put("title", t)
        val big = JSONObject()
        when {
            first.isEmpty() && second.isEmpty() ->
                big.put("imageTextInfoLeft", JSONObject().put("type", 1).put("picInfo", pic(icon)))
            side == 0 -> {
                big.put(
                    "imageTextInfoLeft",
                    JSONObject().put("type", 1).put("picInfo", pic(PIC_BLANK)).put("textInfo", textInfo(first))
                )
                if (showIcon) big.put("picInfo", pic(icon))
            }
            side == 2 -> {
                val left = JSONObject().put("type", 1).put("picInfo", pic(icon))
                if (first.isNotEmpty()) left.put("textInfo", textInfo(first))
                big.put("imageTextInfoLeft", left)
                if (second.isNotEmpty()) {
                    big.put("imageTextInfoRight", JSONObject().put("type", 2).put("textInfo", textInfo(second)))
                }
            }
            else -> {
                big.put("imageTextInfoLeft", JSONObject().put("type", 1).put("picInfo", pic(icon)))
                big.put("imageTextInfoRight", JSONObject().put("type", 2).put("textInfo", textInfo(first)))
            }
        }
        if (side == 0 && first.isNotEmpty()) {
            if (!p.pinnedPadAuto) {
                big.optJSONObject("imageTextInfoLeft")?.optJSONObject("textInfo")
                    ?.put("title", IslandPadding.center(first, p.pinnedPadLen.coerceIn(4, 40) - 3))
            }
        } else {
            IslandPadding.apply(big, p.pinnedPadAuto, p.pinnedPadLen.coerceIn(4, 40))
        }
        val (infoTitle, infoContent) = if (ctx != null) {
            PinnedUtilityActions.expandedInfo(ctx, p)
        } else {
            (first.ifBlank { "ROBIT" }) to (second.ifBlank { "Aksi cepat HyperIsland" })
        }
        val accent = safeHex(p.pinnedColor, "#3482FF")
        val island = JSONObject()
            .put("islandProperty", 1)
            .put("islandPriority", 0)
            .put("islandTimeout", 2_592_000)
            .put("dismissIsland", false)
            .put("highlightColor", safeHex(p.pinnedColor, "#000000"))
            .put("bigIslandArea", big)
            .put("smallIslandArea", smallIsland(icon, null))
        val v2 = paramV2(
            business = "robit_pinned", ticker = infoTitle, tickerPic = icon, aodTitle = infoTitle,
            island = island,
            base = baseInfo(infoTitle, infoContent, null, accent),
            cardIcon = if (showIcon) PIC_APP else null,
            progress = null,
            expand = true,
            canFloat = false,
            quiet = true
        )
        val slotKeys = listOf(ACTION_PIN_1 to PIC_PIN_1, ACTION_PIN_2 to PIC_PIN_2, ACTION_PIN_3 to PIC_PIN_3)
        val actions = PinnedUtilityActions.selected(p)
        val arr = JSONArray()
        for (i in actions.indices) {
            val (aKey, pKey) = slotKeys[i]
            arr.put(
                JSONObject()
                    .put("action", aKey)
                    .put("actionIcon", pKey)
                    .put("actionIconDark", pKey)
                    .put("actionTitle", "")
            )
        }
        v2.put("actions", arr)
        v2.put("timeout", 43_200)
        return localize(JSONObject().put("param_v2", v2).toString())
    }

    fun pinnedSignature(ctx: Context, p: ModulePrefs): String =
        pinnedJson(p, ctx) + "|" + p.islandMode + "|" + p.pinnedIconCustom + "|" +
            p.pinnedTextSide + "|" + p.pinnedPadAuto + "|" + p.pinnedPadLen + "|" +
            p.pinnedIconColor + "|" + p.pinnedAction1 + "|" + p.pinnedAction2 + "|" +
            p.pinnedAction3 + "|" + p.pinnedInfoMode + "|" +
            IconStore.stamp(ctx) + "|" + PinnedIconStore.stamp(ctx)

    fun pinned(ctx: Context, p: ModulePrefs): Notification {
        ensureChannels(ctx)
        val (infoTitle, infoContent) = PinnedUtilityActions.expandedInfo(ctx, p)
        val slotKeys = listOf(ACTION_PIN_1 to PIC_PIN_1, ACTION_PIN_2 to PIC_PIN_2, ACTION_PIN_3 to PIC_PIN_3)
        val selectedActions = PinnedUtilityActions.selected(p)
        val pics = Bundle()
        pics.putParcelable(PIC_APP, Icon.createWithBitmap(pinnedBitmap(ctx, p)))
        pics.putParcelable(PIC_BLANK, Icon.createWithBitmap(blank))
        val builder = baseBuilder(ctx, R.drawable.ic_pin, infoTitle, infoContent)
            .setVisibility(Notification.VISIBILITY_SECRET)
            .setShowWhen(false)
            .setAutoCancel(false)
            .setOnlyAlertOnce(true)
        val actionBundle = Bundle()
        for (i in selectedActions.indices) {
            val def = selectedActions[i]
            val (aKey, pKey) = slotKeys[i]
            val bg = try { Color.parseColor(def.bgHex) } catch (_: Throwable) { Color.parseColor("#3482FF") }
            pics.putParcelable(pKey, Icon.createWithBitmap(IslandIcons.button(ctx, def.iconRes, bg)))
            val pi = PinnedUtilityActions.pendingIntent(ctx, def.id, 310 + i)
            val a = Notification.Action.Builder(Icon.createWithResource(ctx, def.iconRes), tr(def.label), pi).build()
            actionBundle.putParcelable(aKey, a)
            builder.addAction(a)
        }
        val extras = Bundle().apply {
            putBundle("miui.focus.pics", pics)
            putBundle("miui.focus.actions", actionBundle)
        }
        val n = builder.addExtras(extras).build()
        n.contentIntent = openApp(ctx)
        n.extras.putString("miui.focus.param", pinnedJson(p, ctx))
        return n
    }

    private class CallButton(val key: String, val pic: String, val res: Int, val bg: String, val title: String, val intent: PendingIntent)

    private fun speakerIntent(ctx: Context): PendingIntent = PendingIntent.getBroadcast(
        ctx, 21,
        Intent(ctx, CallActionReceiver::class.java).setAction(CallActionReceiver.ACTION_SPEAKER),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    private fun callButtons(ctx: Context, info: CallInfo, p: ModulePrefs): List<CallButton> {
        val out = ArrayList<CallButton>()
        if (info.state == CallState.INCOMING) {
            info.decline?.let { out.add(CallButton(ACTION_CALL_A, PIC_CALL_END, R.drawable.ic_call_end, p.callColorEnd, "Decline", it)) }
            info.answer?.let { out.add(CallButton(ACTION_CALL_B, PIC_CALL_WHITE, R.drawable.ic_call, p.callColorAnswer, "Answer", it)) }
        } else {
            out.add(CallButton(ACTION_CALL_A, PIC_SPEAKER, R.drawable.ic_volume_up, if (CallAudio.speakerOn(ctx)) p.callColorSpeakerOn else p.callColorSpeaker, "Speaker", info.speaker ?: speakerIntent(ctx)))
            info.hangUp?.let { out.add(CallButton(ACTION_CALL_B, PIC_CALL_END, R.drawable.ic_call_end, p.callColorEnd, "Hang up", it)) }
        }
        return out
    }

    fun callStatus(info: CallInfo, p: ModulePrefs? = null): String = when (info.state) {
        CallState.INCOMING -> p?.callTextIncoming?.trim()?.take(16)?.takeIf { it.isNotEmpty() } ?: "Incoming call"
        CallState.OUTGOING -> p?.callTextOutgoing?.trim()?.take(16)?.takeIf { it.isNotEmpty() } ?: "Calling..."
        CallState.ONGOING -> {
            val s = ((System.currentTimeMillis() - info.startedAt) / 1000L).coerceAtLeast(0L)
            if (s >= 3600L) String.format("%d:%02d:%02d", s / 3600, s % 3600 / 60, s % 60)
            else String.format("%02d:%02d", s / 60, s % 60)
        }
    }

    private fun callJson(info: CallInfo, p: ModulePrefs, expand: Boolean, buttons: List<CallButton>): String {
        val status = callStatus(info, p)
        val lead = if (p.callShowAvatar) PIC_AVATAR else PIC_CALL
        val green = "#22C841"
        val left = JSONObject().put("type", 1).put("picInfo", pic(lead))
        val right = JSONObject().put("type", 2).put("textInfo", JSONObject().put("title", status))
        val big = JSONObject().put("imageTextInfoLeft", left).put("imageTextInfoRight", right)
        val island = JSONObject()
            .put("islandProperty", 1)
            .put("islandPriority", 4)
            .put("highlightColor", green)
            .put("bigIslandArea", big)
            .put("smallIslandArea", smallIsland(lead, null))
        val v2 = paramV2(
            business = "robit_call", ticker = info.name, tickerPic = lead, aodTitle = info.name,
            island = island,
            base = baseInfo(info.name, status, null, green),
            cardIcon = if (p.callShowAvatar) PIC_AVATAR else null,
            progress = null,
            expand = expand
        )
        if (p.callButtons && buttons.isNotEmpty()) {
            val arr = JSONArray()
            for (b in buttons) {
                arr.put(
                    JSONObject()
                        .put("action", b.key)
                        .put("actionIcon", b.pic)
                        .put("actionIconDark", b.pic)
                        .put("actionTitle", "")
                )
            }
            v2.put("actions", arr)
        }
        return localize(JSONObject().put("param_v2", v2).toString())
    }

    fun call(ctx: Context, info: CallInfo, p: ModulePrefs, expand: Boolean): Notification {
        ensureChannels(ctx)
        val status = callStatus(info, p)
        val green = Color.parseColor("#22C841")
        if (!useHyper(p)) {
            return LiveUpdates.build(
                ctx, openApp(ctx), R.drawable.ic_call,
                title = info.name, text = status, shortText = status, progress = null,
                accent = green, subText = "Call"
            )
        }
        val buttons = callButtons(ctx, info, p)
        val greenBmp = IslandIcons.flat(ctx, R.drawable.ic_call, green)
        val avatarBmp = if (p.callShowAvatar) CallAvatar.bitmap(ctx, info, p) else null
        val pics = Bundle()
        pics.putParcelable(PIC_CALL, Icon.createWithBitmap(greenBmp))
        if (avatarBmp != null) pics.putParcelable(PIC_AVATAR, Icon.createWithBitmap(avatarBmp))
        for (b in buttons) {
            pics.putParcelable(b.pic, Icon.createWithBitmap(IslandIcons.button(ctx, b.res, Color.parseColor(b.bg))))
        }
        pics.putParcelable(PIC_BLANK, Icon.createWithBitmap(blank))
        val builder = baseBuilder(ctx, R.drawable.ic_call, info.name, status)
            .setLargeIcon(Icon.createWithBitmap(avatarBmp ?: greenBmp))
        val actionBundle = Bundle()
        for (b in buttons) {
            val a = Notification.Action.Builder(Icon.createWithResource(ctx, b.res), tr(b.title), b.intent).build()
            actionBundle.putParcelable(b.key, a)
            builder.addAction(a)
        }
        val extras = Bundle()
        extras.putBundle("miui.focus.pics", pics)
        extras.putBundle("miui.focus.actions", actionBundle)
        val n = builder.addExtras(extras).build()
        n.extras.putString("miui.focus.param", callJson(info, p, expand, buttons))
        return n
    }

    fun isXiaomiFamily(): Boolean {
        val maker = Build.MANUFACTURER.lowercase()
        return maker.contains("xiaomi") || maker.contains("redmi") || maker.contains("poco")
    }

    fun useHyper(p: ModulePrefs): Boolean {
        if (com.robit.id.BuildConfig.HYPER_ONLY) return true
        return when (p.islandMode) {
            "hyper" -> isXiaomiFamily()
            "live" -> false
            else -> isXiaomiFamily()
        }
    }

    private fun clean(s: String): String = s.replace("\u2007", "").trim()

    private fun joinLine(a: String, b: String?): String =
        listOfNotNull(a.takeIf { it.isNotBlank() }, b?.takeIf { it.isNotBlank() }).joinToString("  -  ")

    private fun chargingLive(ctx: Context, s: BatterySnapshot, eta: Int?, p: ModulePrefs, merged: Boolean): Notification {
        val t = IslandText.charging(ctx, s, eta, p)
        val level = s.level.coerceIn(0, 100)
        val base = clean(joinLine(t.content, t.sub))
        val temp = if (merged) IslandText.temperature(s, p) else null
        val tempLine = temp?.let { clean(joinLine(it.title, it.sub)) }
        val body = if (tempLine.isNullOrBlank()) base else "$base  -  $tempLine"
        return LiveUpdates.build(
            ctx, openApp(ctx), R.drawable.ic_bolt,
            title = clean(t.cardTitle), text = body,
            shortText = clean(com.robit.id.battery.formatWatts(s.watts)), progress = if (p.chgShowBar) level else null,
            accent = Color.parseColor(p.chgBarColor),
            subText = "Charging"
        )
    }

    private fun temperatureLive(ctx: Context, s: BatterySnapshot, p: ModulePrefs): Notification {
        val t = IslandText.temperature(s, p)
        return LiveUpdates.build(
            ctx, openApp(ctx), R.drawable.ic_thermostat,
            title = clean(t.cardTitle), text = clean(joinLine(t.content, t.sub)),
            shortText = clean(t.title), progress = null,
            accent = Color.parseColor(ThermalState.of(s.tempC).hex),
            subText = "Temperature"
        )
    }

    private fun stepsLive(ctx: Context, steps: Int, p: ModulePrefs): Notification {
        val t = IslandText.steps(steps, p.stepGoal, p)
        val pct = if (p.stepGoal > 0) (steps * 100L / p.stepGoal).toInt().coerceIn(0, 100) else 0
        return LiveUpdates.build(
            ctx, openApp(ctx), R.drawable.ic_directions_walk,
            title = clean(t.cardTitle), text = clean(joinLine(t.content, t.sub)),
            shortText = IslandText.count(steps), progress = if (p.stepShowBar) pct else null,
            accent = Color.parseColor(p.stepColor),
            subText = "Steps"
        )
    }

    private fun connectivityLive(
        ctx: Context,
        kind: ConnKind,
        on: Boolean,
        detail: String?,
        p: ModulePrefs,
        persistent: Boolean = false,
    ): Notification {
        val name = connName(kind, on, detail)
        return LiveUpdates.build(
            ctx, openApp(ctx), connRes(kind, on),
            title = connState(kind, on, name != null),
            text = name ?: connLabel(kind),
            shortText = if (on) "On" else "Off", progress = null,
            accent = Color.parseColor(connAccent(kind, on)),
            timeoutMs = if (persistent) 0L else p.connSeconds.coerceIn(2, 10) * 1000L,
            subText = "Connectivity"
        )
    }

    const val ID_WEATHER = 1006
    const val ID_ALERT = 1007
    private const val PIC_ALERT = "miui.focus.pic_alert"
    private const val PIC_SCORE = "miui.focus.pic_score"
    private const val PIC_WX = "miui.focus.pic_wx"
    private const val ACTION_CLOSE_KEY = "miui.focus.action_close"

    fun kickoffLabel(ctx: Context, m: MatchInfo): String {
        val zone = java.time.ZoneId.systemDefault()
        val day = java.time.Instant.ofEpochMilli(m.kickoff).atZone(zone).toLocalDate()
        val today = java.time.LocalDate.now(zone)
        val time = android.text.format.DateFormat.getTimeFormat(ctx).format(java.util.Date(m.kickoff))
        return when (day) {
            today -> "Today $time"
            today.plusDays(1) -> "Tomorrow $time"
            else -> java.text.SimpleDateFormat("EEE d MMM", com.robit.id.i18n.Lang.locale).format(java.util.Date(m.kickoff)) + " " + time
        }
    }

    fun matchStatusLine(ctx: Context, m: MatchInfo): String {
        val status = when (m.state) {
            "in" -> m.detail.ifBlank { "Live" }
            "post" -> "Full time"
            else -> "Kick-off " + kickoffLabel(ctx, m)
        }
        return if (m.leagueName.isBlank()) status else status + "  -  " + m.leagueName
    }

    fun matchTitle(m: MatchInfo): String =
        if (m.state == "pre") "${m.home.name} vs ${m.away.name}" else "${m.home.name} ${m.homeScore} - ${m.awayScore} ${m.away.name}"

    private fun matchScoreLabel(ctx: Context, m: MatchInfo): String =
        if (m.state == "pre") android.text.format.DateFormat.getTimeFormat(ctx).format(java.util.Date(m.kickoff)) else "${m.homeScore}-${m.awayScore}"

    private fun closeIntent(ctx: Context): PendingIntent =
        PendingIntent.getBroadcast(
            ctx, 4242,
            Intent(ctx, MatchCloseReceiver::class.java).setAction(MatchCloseReceiver.ACTION),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

    fun matchJson(ctx: Context, m: MatchInfo, p: ModulePrefs, expand: Boolean): String {
        val accent = if (m.live) "#34C759" else "#8E8E93"
        val left = JSONObject().put("type", 1)
            .put("picInfo", pic(PIC_HOME))
            .put("textInfo", JSONObject().put("title", m.homeScore))
        val right = JSONObject().put("type", 2)
            .put("picInfo", pic(PIC_AWAY))
            .put("textInfo", JSONObject().put("title", m.awayScore))
        val big = JSONObject().put("imageTextInfoLeft", left).put("imageTextInfoRight", right)
        IslandPadding.apply(big, p.matchPadAuto, p.matchPadLen)
        val island = JSONObject()
            .put("islandProperty", 1)
            .put("islandPriority", 1)
            .put("highlightColor", accent)
            .put("bigIslandArea", big)
            .put("smallIslandArea", smallIsland(PIC_SCORE, null))
        val progress = if (m.live) {
            JSONObject().put("progress", (m.minute * 100 / 90).coerceIn(0, 100)).put("colorProgress", accent)
        } else null
        val hint = JSONObject()
            .put("type", 1)
            .put("title", "Tracking this match")
            .put("actionInfo", JSONObject().put("action", ACTION_CLOSE_KEY))
        val v2 = paramV2(
            business = "robit_match", ticker = matchTitle(m), tickerPic = PIC_PAIR, aodTitle = matchTitle(m),
            island = island,
            base = baseInfo(matchTitle(m), matchStatusLine(ctx, m), null, accent),
            cardIcon = PIC_PAIR,
            progress = progress,
            expand = expand,
            hint = hint
        )
        return localize(JSONObject().put("param_v2", v2).toString())
    }

    fun matchSignature(ctx: Context, m: MatchInfo, p: ModulePrefs, logos: Boolean): String =
        matchJson(ctx, m, p, false) + "|" + p.islandMode + "|" + logos

    fun match(
        ctx: Context,
        m: MatchInfo,
        home: Bitmap?,
        away: Bitmap?,
        pair: Bitmap?,
        p: ModulePrefs,
        expand: Boolean,
    ): Notification {
        ensureChannels(ctx)
        if (!useHyper(p)) return matchLive(ctx, m, pair)
        val pics = Bundle()
        pics.putParcelable(PIC_HOME, Icon.createWithBitmap(home ?: MatchLogos.placeholder()))
        pics.putParcelable(PIC_AWAY, Icon.createWithBitmap(away ?: MatchLogos.placeholder()))
        pics.putParcelable(PIC_PAIR, Icon.createWithBitmap(pair ?: MatchLogos.pair(home, away)))
        pics.putParcelable(PIC_SCORE, Icon.createWithBitmap(MatchLogos.scoreBitmap(matchScoreLabel(ctx, m))))
        pics.putParcelable(PIC_BLANK, Icon.createWithBitmap(blank))
        val close = Notification.Action.Builder(Icon.createWithResource(ctx, R.drawable.ic_close), "Close", closeIntent(ctx)).build()
        val actionBundle = Bundle()
        actionBundle.putParcelable(ACTION_CLOSE_KEY, close)
        val extras = Bundle()
        extras.putBundle("miui.focus.pics", pics)
        extras.putBundle("miui.focus.actions", actionBundle)
        val n = baseBuilder(ctx, R.drawable.ic_soccer, matchTitle(m), matchStatusLine(ctx, m))
            .setLargeIcon(Icon.createWithBitmap(pair ?: MatchLogos.pair(home, away)))
            .addAction(close)
            .addExtras(extras)
            .build()
        n.extras.putString("miui.focus.param", matchJson(ctx, m, p, expand))
        return n
    }

    private fun matchLive(ctx: Context, m: MatchInfo, pair: Bitmap?): Notification =
        LiveUpdates.build(
            ctx, openApp(ctx), R.drawable.ic_soccer,
            title = matchTitle(m), text = matchStatusLine(ctx, m),
            shortText = matchScoreLabel(ctx, m),
            progress = if (m.live) (m.minute * 100 / 90).coerceIn(0, 100) else null,
            accent = Color.parseColor("#34C759"),
            largeIcon = pair ?: MatchLogos.pair(null, null),
            subText = "Matchday",
            closeIntent = closeIntent(ctx)
        )

    fun weatherTemp(c: Double, p: ModulePrefs): String {
        val t = if (p.tempUseF) c * 9.0 / 5.0 + 32.0 else c
        return "${t.roundToInt()}°" + (if (p.tempUseF) "F" else "C")
    }

    fun weatherRange(w: Weather, p: ModulePrefs): String {
        fun conv(c: Double): Int = (if (p.tempUseF) c * 9.0 / 5.0 + 32.0 else c).roundToInt()
        val parts = ArrayList<String>()
        if (p.weatherShowFeels) parts.add("Feels ${conv(w.feels)}°")
        if (p.weatherShowRange) parts.add("H ${conv(w.high)}°  L ${conv(w.low)}°")
        if (p.weatherShowHumidity) parts.add("${w.humidity}%")
        if (p.weatherShowWind) parts.add("${w.wind.roundToInt()} km/h")
        val cityName = p.weatherCity
        if (p.weatherShowCity && cityName.isNotBlank()) parts.add(cityName.substringBefore(","))
        return if (parts.isEmpty()) WeatherCodes.label(w.code, w.day) else parts.joinToString("  -  ")
    }

    fun weatherHeadline(w: Weather, p: ModulePrefs): String =
        if (p.weatherShowCondition) weatherTemp(w.temp, p) + "  " + WeatherCodes.label(w.code, w.day) else weatherTemp(w.temp, p)

    fun weatherBitmap(ctx: Context, w: Weather): Bitmap {
        val base = Color.parseColor(WeatherCodes.accent(w.code, w.day))
        return IslandIcons.glyph(ctx, WeatherCodes.kind(w.code, w.day), IslandIcons.lighten(base, 0.3f), base)
    }

    private fun weatherRes(w: Weather): Int = when (WeatherCodes.kind(w.code, w.day)) {
        IslandIcons.Kind.WX_SUN -> R.drawable.ic_wx_sun
        IslandIcons.Kind.WX_NIGHT -> R.drawable.ic_wx_night
        IslandIcons.Kind.WX_PARTLY -> R.drawable.ic_wx_partly
        IslandIcons.Kind.WX_RAIN -> R.drawable.ic_wx_rain
        IslandIcons.Kind.WX_POUR -> R.drawable.ic_wx_pour
        IslandIcons.Kind.WX_SNOW -> R.drawable.ic_wx_snow
        IslandIcons.Kind.WX_STORM -> R.drawable.ic_wx_storm
        IslandIcons.Kind.WX_FOG -> R.drawable.ic_wx_fog
        else -> R.drawable.ic_wx_cloud
    }

    fun weatherJson(ctx: Context, w: Weather, p: ModulePrefs, expand: Boolean): String {
        val temp = weatherTemp(w.temp, p)
        val label = if (p.weatherShowCondition) WeatherCodes.label(w.code, w.day) else weatherRange(w, p)
        val accent = WeatherCodes.accent(w.code, w.day)
        val left = JSONObject().put("type", 1)
            .put("picInfo", pic(PIC_WX))
            .put("textInfo", JSONObject().put("title", temp))
        val right = JSONObject().put("type", 2)
            .put("textInfo", JSONObject().put("title", label))
        val big = JSONObject().put("imageTextInfoLeft", left).put("imageTextInfoRight", right)
        IslandPadding.apply(big, p.weatherPadAuto, p.weatherPadLen)
        val island = JSONObject()
            .put("islandProperty", 1)
            .put("islandPriority", 0)
            .put("highlightColor", accent)
            .put("bigIslandArea", big)
            .put("smallIslandArea", smallIsland(PIC_WX, null))
        val v2 = paramV2(
            business = "robit_weather", ticker = weatherHeadline(w, p), tickerPic = PIC_WX, aodTitle = weatherHeadline(w, p),
            island = island,
            base = baseInfo(weatherHeadline(w, p), weatherRange(w, p), null, accent),
            cardIcon = PIC_WX,
            progress = null,
            expand = expand
        )
        return localize(JSONObject().put("param_v2", v2).toString())
    }

    fun weatherSignature(ctx: Context, w: Weather, p: ModulePrefs): String =
        weatherJson(ctx, w, p, false) + "|" + p.islandMode

    fun weather(ctx: Context, w: Weather, p: ModulePrefs, expand: Boolean): Notification {
        ensureChannels(ctx)
        if (!useHyper(p)) return weatherLive(ctx, w, p)
        val bmp = weatherBitmap(ctx, w)
        val pics = Bundle()
        pics.putParcelable(PIC_WX, Icon.createWithBitmap(bmp))
        pics.putParcelable(PIC_BLANK, Icon.createWithBitmap(blank))
        val n = baseBuilder(ctx, weatherRes(w), weatherHeadline(w, p), weatherRange(w, p))
            .setLargeIcon(Icon.createWithBitmap(bmp))
            .addExtras(Bundle().apply { putBundle("miui.focus.pics", pics) })
            .build()
        n.extras.putString("miui.focus.param", weatherJson(ctx, w, p, expand))
        return n
    }

    private fun weatherLive(ctx: Context, w: Weather, p: ModulePrefs): Notification {
        val temp = weatherTemp(w.temp, p)
        return LiveUpdates.build(
            ctx, openApp(ctx), weatherRes(w),
            title = weatherHeadline(w, p),
            text = weatherRange(w, p),
            shortText = "${(if (p.tempUseF) w.temp * 9.0 / 5.0 + 32.0 else w.temp).roundToInt()}°",
            progress = null,
            accent = Color.parseColor(WeatherCodes.accent(w.code, w.day)),
            subText = "Weather"
        )
    }

    private val textKeys = setOf("title", "content", "subContent", "frontTitle", "ticker", "aodTitle", "subTitle", "text", "label")

    private fun translateNode(node: JSONObject) {
        val keys = ArrayList<String>()
        val it = node.keys()
        while (it.hasNext()) keys.add(it.next())
        for (k in keys) {
            when (val v = node.opt(k)) {
                is String -> if (k in textKeys) node.put(k, tr(v))
                is JSONObject -> translateNode(v)
                is JSONArray -> for (i in 0 until v.length()) (v.opt(i) as? JSONObject)?.let { translateNode(it) }
            }
        }
    }

    private fun localize(json: String): String {
        if (!Lang.translating) return json
        return try {
            val root = JSONObject(json)
            translateNode(root)
            root.toString()
        } catch (e: Throwable) {
            json
        }
    }

    private fun alertAccent(level: Int): String = when (level) {
        2 -> "#FF3B30"
        1 -> "#FF9500"
        else -> "#FFCC00"
    }

    private fun alertDistance(a: WeatherAlert): String = if (a.distanceKm > 0) "${a.distanceKm} km" else "Local"

    private fun alertBitmap(ctx: Context, level: Int): Bitmap {
        val size = 192
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(bmp)
        val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        paint.color = Color.parseColor(alertAccent(level))
        canvas.drawCircle(size / 2f, size / 2f, size / 2f, paint)
        val d = ctx.getDrawable(R.drawable.ic_error)?.mutate()
        if (d != null) {
            d.setTint(Color.WHITE)
            val inset = size / 5
            d.setBounds(inset, inset, size - inset, size - inset)
            d.draw(canvas)
        }
        return bmp
    }

    fun alertJson(a: WeatherAlert, expand: Boolean): String {
        val accent = alertAccent(a.level)
        val left = JSONObject().put("type", 1)
            .put("picInfo", pic(PIC_ALERT))
            .put("textInfo", JSONObject().put("title", a.kind))
        val right = JSONObject().put("type", 2)
            .put("textInfo", JSONObject().put("title", alertDistance(a)))
        val big = JSONObject().put("imageTextInfoLeft", left).put("imageTextInfoRight", right)
        val island = JSONObject()
            .put("islandProperty", 1)
            .put("islandPriority", 3)
            .put("highlightColor", accent)
            .put("bigIslandArea", big)
            .put("smallIslandArea", smallIsland(PIC_ALERT, null))
        val v2 = paramV2(
            business = "robit_alert", ticker = a.title, tickerPic = PIC_ALERT, aodTitle = a.title,
            island = island,
            base = baseInfo(a.title, a.detail, a.source + "  -  " + alertDistance(a), accent),
            cardIcon = PIC_ALERT,
            progress = null,
            expand = expand
        )
        return localize(JSONObject().put("param_v2", v2).toString())
    }

    fun alertSignature(a: WeatherAlert, p: ModulePrefs): String = alertJson(a, false) + "|" + p.islandMode

    fun alert(ctx: Context, a: WeatherAlert, p: ModulePrefs, expand: Boolean): Notification {
        ensureChannels(ctx)
        if (!useHyper(p)) {
            return LiveUpdates.build(
                ctx, openApp(ctx), R.drawable.ic_error,
                title = a.title,
                text = a.detail,
                shortText = a.kind,
                progress = null,
                accent = Color.parseColor(alertAccent(a.level)),
                subText = "Weather alert"
            )
        }
        val bmp = alertBitmap(ctx, a.level)
        val pics = Bundle()
        pics.putParcelable(PIC_ALERT, Icon.createWithBitmap(bmp))
        pics.putParcelable(PIC_BLANK, Icon.createWithBitmap(blank))
        val n = baseBuilder(ctx, R.drawable.ic_error, a.title, a.detail)
            .setLargeIcon(Icon.createWithBitmap(bmp))
            .addExtras(Bundle().apply { putBundle("miui.focus.pics", pics) })
            .build()
        n.extras.putString("miui.focus.param", alertJson(a, expand))
        return n
    }

    fun simpleIsland(
        ctx: Context,
        title: String,
        subtitle: String,
        accentHex: String = "#3482FF",
        progress: Int? = null,
        contentIntent: android.app.PendingIntent? = null,
        iconKind: IslandIcons.Kind = IslandIcons.Kind.BOLT,
        smallIconRes: Int = R.drawable.ic_bolt,
        actions: List<Triple<String, Int, PendingIntent>> = emptyList(),
        picKey: String = "miui.focus.pic_robit_sub",
        customBitmap: Bitmap? = null,
        business: String = "robit_sub",
        silent: Boolean = false,
        hideOnLockScreen: Boolean = false,
        transientAutoDismiss: Boolean = false,
        explicitTimeoutMs: Long? = null,
    ): Notification {
        ensureChannels(ctx)
        val p = ModulePrefs(ctx)
        val secretOnLock = hideOnLockScreen && p.hideIslandOnLockScreen
        val accent = try { Color.parseColor(accentHex) } catch (_: Throwable) { Color.parseColor("#3482FF") }
        val target = contentIntent ?: openApp(ctx)
        val bmp = customBitmap ?: IslandIcons.glyph(ctx, iconKind, IslandIcons.lighten(accent, 0.3f), accent)
        if (!useHyper(p)) {
            return LiveUpdates.build(
                ctx, target, smallIconRes,
                title = title,
                text = subtitle,
                shortText = subtitle.ifBlank { title },
                progress = progress,
                accent = accent,
                largeIcon = customBitmap,
                subText = "ROBIT",
                hideOnLockScreen = secretOnLock
            )
        }
        val pics = Bundle().apply {
            putParcelable(picKey, Icon.createWithBitmap(bmp))
            putParcelable(PIC_BLANK, Icon.createWithBitmap(blank))
        }
        val left = JSONObject().put("type", 1)
            .put("picInfo", pic(picKey))
            .put("textInfo", JSONObject().put("title", title))
        val big = JSONObject().put("imageTextInfoLeft", left)
            .put("imageTextInfoRight", JSONObject().put("type", 2).put("textInfo", JSONObject().put("title", subtitle)))
        val island = JSONObject()
            .put("islandProperty", 1)
            .put("islandPriority", 2)
            .put("islandOrder", true)
            .put("highlightColor", accentHex)
            .put("bigIslandArea", big)
            .put("smallIslandArea", smallIsland(picKey, null))
        val progObj = progress?.let {
            JSONObject().put("progress", it.coerceIn(0, 100)).put("color", accentHex)
        }
        val v2 = paramV2(
            business = business, ticker = title, tickerPic = picKey, aodTitle = title,
            island = island,
            base = baseInfo(title, subtitle, null, accentHex),
            cardIcon = picKey,
            progress = progObj,
            expand = false,
            quiet = secretOnLock || silent
        )
        val paramJson = localize(JSONObject().put("param_v2", v2).toString())
        val timeoutMs = when {
            explicitTimeoutMs != null && explicitTimeoutMs > 0L -> explicitTimeoutMs
            transientAutoDismiss -> {
                val scrollMs = IslandMarquee.totalMs(paramJson)
                if (scrollMs > 0L) (scrollMs + 600L).coerceIn(3_000L, 18_000L) else 3_000L
            }
            else -> 0L
        }
        val builder = baseBuilder(ctx, smallIconRes, title, subtitle)
            .setContentIntent(target)
            .setLargeIcon(Icon.createWithBitmap(bmp))
            .setOnlyAlertOnce(true)
            .apply {
                if (transientAutoDismiss || timeoutMs > 0L) {
                    setOngoing(false)
                    setAutoCancel(true)
                    setTimeoutAfter(timeoutMs)
                }
                if (secretOnLock) setVisibility(Notification.VISIBILITY_SECRET)
                if (progress != null) setProgress(100, progress.coerceIn(0, 100), false)
            }
            .addExtras(Bundle().apply { putBundle("miui.focus.pics", pics) })
        for ((label, res, pi) in actions) {
            builder.addAction(Notification.Action.Builder(Icon.createWithResource(ctx, res), label, pi).build())
        }
        val n = builder.build()
        n.extras.putString("miui.focus.param", paramJson)
        return n
    }

    fun lyrics(
        ctx: Context,
        title: String,
        artist: String,
        lyricPhrase: String,
    ): Notification {
        ensureChannels(ctx)
        val p = ModulePrefs(ctx)
        val accentHex = "#EC4899"
        val accent = Color.parseColor(accentHex)
        // No cover art bitmap: keep a lightweight small music note icon so it never duplicates HyperOS media island
        val iconBmp = IslandIcons.flat(ctx, R.drawable.ic_music_note, Color.parseColor("#F472B6"), 64)
        val shortTitle = PhraseChunker.splitIntoPhrases(title, maxChars = 14).firstOrNull() ?: "Musik"
        val rightText = lyricPhrase.trim().ifBlank { artist.trim().ifBlank { shortTitle } }
        val sub = artist.trim().ifBlank { shortTitle }
        if (!useHyper(p)) {
            return LiveUpdates.build(
                ctx, openApp(ctx), R.drawable.ic_music_note,
                title = shortTitle,
                text = rightText,
                shortText = rightText,
                progress = null,
                accent = accent,
                largeIcon = null,
                subText = "Lyrics"
            )
        }
        val pics = Bundle().apply {
            putParcelable(PIC_LYRICS, Icon.createWithBitmap(iconBmp))
            putParcelable(PIC_BLANK, Icon.createWithBitmap(blank))
        }
        val left = JSONObject().put("type", 1)
            .put("picInfo", pic(PIC_LYRICS))
            .put("textInfo", JSONObject().put("title", shortTitle))
        val right = JSONObject().put("type", 2)
            .put("textInfo", JSONObject().put("title", rightText))
        val big = JSONObject()
            .put("imageTextInfoLeft", left)
            .put("imageTextInfoRight", right)
        val island = JSONObject()
            .put("islandProperty", 1)
            .put("islandPriority", 5)
            .put("islandOrder", true)
            .put("highlightColor", accentHex)
            .put("bigIslandArea", big)
            .put("smallIslandArea", smallIsland(PIC_LYRICS, null))
        val v2 = paramV2(
            business = "robit_lyrics",
            ticker = rightText,
            tickerPic = PIC_LYRICS,
            aodTitle = shortTitle,
            island = island,
            base = baseInfo(shortTitle, rightText, sub, accentHex),
            cardIcon = null,
            progress = null,
            expand = false,
            canFloat = false,
            quiet = true
        )
        val n = baseBuilder(ctx, R.drawable.ic_music_note, shortTitle, rightText)
            .setContentIntent(openApp(ctx))
            .setOnlyAlertOnce(true)
            .addExtras(Bundle().apply { putBundle("miui.focus.pics", pics) })
            .build()
        n.extras.putString("miui.focus.param", localize(JSONObject().put("param_v2", v2).toString()))
        return n
    }
}
