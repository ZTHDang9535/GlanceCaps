package com.robit.id.island

import android.content.Context
import com.robit.id.battery.BatterySnapshot
import com.robit.id.battery.ThermalState
import com.robit.id.battery.formatEta
import com.robit.id.battery.formatTemp
import com.robit.id.battery.formatWatts
import com.robit.id.data.ModulePrefs
import java.util.Date
import java.util.Locale

object IslandText {

    data class Texts(
        val title: String,
        val subtitle: String,
        val cardTitle: String = title,
        val content: String = subtitle,
        val sub: String? = null,
    )

    private const val FIG = '\u2007'

    fun fig(text: String, width: Int): String =
        if (text.length >= width) text else FIG.toString().repeat(width - text.length) + text

    fun clock(ctx: Context, etaMin: Int): String {
        val t = android.text.format.DateFormat.getTimeFormat(ctx)
            .format(Date(System.currentTimeMillis() + etaMin * 60_000L))
        return if (t.indexOf(':') == 1) FIG + t else t
    }

    private fun etaText(min: Int): String =
        if (min >= 60) formatEta(min) else fig("$min min", 6)

    fun count(n: Int): String = String.format(Locale.getDefault(), "%,d", n)

    fun charging(ctx: Context, s: BatterySnapshot, eta: Int?, p: ModulePrefs): Texts {
        val validWatts = s.watts in 0.5f..250f
        val isFast = s.charging && !s.full && validWatts && s.watts >= 15f
        val title = when {
            s.full -> "Fully charged"
            !s.charging -> "${s.level}%"
            p.chgShowWatts && validWatts -> fig(formatWatts(s.watts), 6)
            isFast && p.chargingAdvancedEnabled -> "Fast Charging"
            else -> "Charging"
        }
        if (!s.charging) return Texts(title, "Not charging")

        val parts = ArrayList<String>()
        if (p.chgShowPercent) parts.add(fig("${s.level}%", 4))
        if (p.chargingAdvancedEnabled && isFast && p.chgShowWatts) {
            parts.add("Fast")
        }
        if (p.chargingAdvancedEnabled && s.tempC in 1f..80f) {
            parts.add(formatTemp(s.tempC, p.tempUseF))
        }
        val remaining = if (!s.full && p.chgShowRemaining) {
            if (eta != null) etaText(eta) else null
        } else null
        if (!s.full && p.chgShowClock && eta != null) parts.add(clock(ctx, eta))

        val all = parts + listOfNotNull(remaining)
        var content = parts.joinToString(" • ")
        var sub = remaining
        if (content.isEmpty()) {
            content = sub ?: if (isFast) "Fast Charging" else "Charging"
            sub = null
        }
        return Texts(title, all.joinToString(" • "), title, content, sub)
    }

    fun temperature(s: BatterySnapshot, p: ModulePrefs): Texts {
        val title = fig(formatTemp(s.tempC, p.tempUseF), 6)
        val label = if (p.tempShowLabel) ThermalState.of(s.tempC).label else ""
        return Texts(title, label, title, "Battery temperature", label.ifEmpty { null })
    }

    fun steps(steps: Int, goal: Int, p: ModulePrefs): Texts {
        val g = goal.coerceAtLeast(1)
        val pct = (steps * 100L / g).toInt().coerceIn(0, 100)
        val goalText = "Goal ${count(g)}"
        return Texts(
            title = "${count(steps)} steps",
            subtitle = "",
            cardTitle = "${count(steps)} steps",
            content = goalText,
            sub = if (p.stepShowPercent) "$pct%" else null
        )
    }
}
