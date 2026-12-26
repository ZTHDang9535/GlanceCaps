package com.robit.id.prayer

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.LocationManager
import androidx.core.content.ContextCompat
import com.robit.id.data.ModulePrefs
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.atan
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin
import kotlin.math.tan

data class CityPreset(val name: String, val lat: Double, val lon: Double)

data class PrayerEntry(val name: String, val minutesOfDay: Int) {
    val timeText: String
        get() {
            val m = ((minutesOfDay % 1440) + 1440) % 1440
            return String.format(Locale.US, "%02d:%02d", m / 60, m % 60)
        }
}

data class DailyPrayerSchedule(
    val dayKey: Int,
    val city: String,
    val prayers: List<PrayerEntry>,
)

data class NextPrayer(
    val name: String,
    val timeText: String,
    val minutesLeft: Int,
)

/**
 * Pure Kotlin offline prayer time calculation using Kemenag RI parameters:
 * Fajr angle 20.0°, Isha angle 18.0°, Shafi'i Asr (shadow factor 1), +2 min ihtiyat.
 * Recalculates once per day or when coordinates change.
 */
object PrayerTimes {
    val CITIES: List<CityPreset> = listOf(
        CityPreset("Jakarta", -6.2088, 106.8456),
        CityPreset("Bandung", -6.9175, 107.6191),
        CityPreset("Cianjur", -6.8168, 107.1425),
        CityPreset("Surabaya", -7.2575, 112.7521),
        CityPreset("Yogyakarta", -7.7956, 110.3695),
        CityPreset("Semarang", -6.9667, 110.4167),
        CityPreset("Medan", 3.5952, 98.6722),
        CityPreset("Palembang", -2.9761, 104.7754),
        CityPreset("Makassar", -5.1477, 119.4327),
        CityPreset("Denpasar", -8.6705, 115.2126),
        CityPreset("Balikpapan", -1.2379, 116.8529),
        CityPreset("Banda Aceh", 5.5483, 95.3238),
    )

    @Volatile
    private var cached: DailyPrayerSchedule? = null

    @Volatile
    private var cachedLat = 0.0

    @Volatile
    private var cachedLon = 0.0

    fun todaySchedule(prefs: ModulePrefs): DailyPrayerSchedule {
        val cal = Calendar.getInstance()
        val dayKey = cal.get(Calendar.YEAR) * 1000 + cal.get(Calendar.DAY_OF_YEAR)
        val lat = prefs.prayerLat.toDouble()
        val lon = prefs.prayerLon.toDouble()
        val existing = cached
        if (existing != null && existing.dayKey == dayKey &&
            abs(cachedLat - lat) < 0.001 && abs(cachedLon - lon) < 0.001
        ) {
            return existing
        }
        val tzHours = TimeZone.getDefault().getOffset(cal.timeInMillis) / 3_600_000.0
        val computed = calculate(
            year = cal.get(Calendar.YEAR),
            month = cal.get(Calendar.MONTH) + 1,
            day = cal.get(Calendar.DAY_OF_MONTH),
            lat = lat,
            lon = lon,
            tzHours = tzHours,
            dayKey = dayKey,
            city = prefs.prayerCity
        )
        cached = computed
        cachedLat = lat
        cachedLon = lon
        return computed
    }

    fun nextPrayer(prefs: ModulePrefs): NextPrayer? {
        val sched = todaySchedule(prefs)
        val cal = Calendar.getInstance()
        val nowMin = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
        for (entry in sched.prayers) {
            if (entry.minutesOfDay > nowMin) {
                return NextPrayer(entry.name, entry.timeText, entry.minutesOfDay - nowMin)
            }
        }
        // After Isya, next is tomorrow's Subuh
        val subuh = sched.prayers.firstOrNull() ?: return null
        return NextPrayer(subuh.name, subuh.timeText, (1440 - nowMin) + subuh.minutesOfDay)
    }

    /** Returns NextPrayer only when within the configured reminder window before Adzan. */
    fun activeCountdown(prefs: ModulePrefs): NextPrayer? {
        if (!prefs.prayerEnabled) return null
        val next = nextPrayer(prefs) ?: return null
        val window = prefs.prayerRemindMin.coerceIn(5, 60)
        return if (next.minutesLeft in 1..window) next else null
    }

    /** One-shot read of lastKnownLocation without starting GPS updates. */
    fun tryApplyLastKnownLocation(ctx: Context, prefs: ModulePrefs): Boolean {
        val fine = ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        if (!fine && !coarse) return false
        return try {
            val lm = ctx.getSystemService(LocationManager::class.java) ?: return false
            val loc = (if (fine) lm.getLastKnownLocation(LocationManager.GPS_PROVIDER) else null)
                ?: lm.getLastKnownLocation(LocationManager.NETWORK_PROVIDER)
                ?: lm.getLastKnownLocation(LocationManager.PASSIVE_PROVIDER)
                ?: return false
            prefs.prayerLat = loc.latitude.toFloat()
            prefs.prayerLon = loc.longitude.toFloat()
            prefs.prayerCity = String.format(Locale.US, "%.2f, %.2f", loc.latitude, loc.longitude)
            cached = null
            true
        } catch (_: Throwable) {
            false
        }
    }

    fun calculate(
        year: Int,
        month: Int,
        day: Int,
        lat: Double,
        lon: Double,
        tzHours: Double,
        dayKey: Int,
        city: String,
    ): DailyPrayerSchedule {
        val jd = julianDate(year, month, day)
        val d = jd - 2451545.0
        val g = fixAngle(357.529 + 0.98560028 * d)
        val q = fixAngle(280.459 + 0.98564736 * d)
        val l = fixAngle(q + 1.915 * sinDeg(g) + 0.020 * sinDeg(2.0 * g))
        val e = 23.439 - 0.00000036 * d
        val ra = atan2Deg(cosDeg(e) * sinDeg(l), cosDeg(l)) / 15.0
        val decl = asinDeg(sinDeg(e) * sinDeg(l))
        val eqTime = q / 15.0 - fixHour(ra)

        val dhuhr = 12.0 + tzHours - lon / 15.0 - eqTime
        val fajr = dhuhr - hourAngle(-20.0, lat, decl)
        val isha = dhuhr + hourAngle(-18.0, lat, decl)
        val maghrib = dhuhr + hourAngle(-0.833, lat, decl)
        val asrAlt = atanDeg(1.0 / (1.0 + tanDeg(abs(lat - decl))))
        val asr = dhuhr + hourAngle(asrAlt, lat, decl)

        // Kemenag RI standard: +2 minutes ihtiyat rounding up
        fun toMin(hours: Double): Int = ((hours * 60.0) + 2.0).toInt().coerceIn(0, 1439)

        val list = listOf(
            PrayerEntry("Subuh", toMin(fajr)),
            PrayerEntry("Dzuhur", toMin(dhuhr)),
            PrayerEntry("Ashar", toMin(asr)),
            PrayerEntry("Maghrib", toMin(maghrib)),
            PrayerEntry("Isya", toMin(isha)),
        )
        return DailyPrayerSchedule(dayKey, city, list)
    }

    /**
     * Computes solar hour angle in hours for a given solar elevation angle in degrees
     * (positive above horizon for Asr, negative depression below horizon for Fajr/Maghrib/Isha).
     */
    private fun hourAngle(elevationDeg: Double, lat: Double, decl: Double): Double {
        val num = sinDeg(elevationDeg) - sinDeg(lat) * sinDeg(decl)
        val den = cosDeg(lat) * cosDeg(decl)
        val ratio = (num / den).coerceIn(-1.0, 1.0)
        return acosDeg(ratio) / 15.0
    }

    private fun julianDate(year: Int, month: Int, day: Int): Double {
        var y = year
        var m = month
        if (m <= 2) {
            y -= 1
            m += 12
        }
        val a = floor(y / 100.0)
        val b = 2 - a + floor(a / 4.0)
        return floor(365.25 * (y + 4716)) + floor(30.6001 * (m + 1)) + day + b - 1524.5
    }

    private fun deg2rad(d: Double) = d * Math.PI / 180.0
    private fun rad2deg(r: Double) = r * 180.0 / Math.PI
    private fun sinDeg(d: Double) = sin(deg2rad(d))
    private fun cosDeg(d: Double) = cos(deg2rad(d))
    private fun tanDeg(d: Double) = tan(deg2rad(d))
    private fun asinDeg(x: Double) = rad2deg(asin(x.coerceIn(-1.0, 1.0)))
    private fun acosDeg(x: Double) = rad2deg(acos(x.coerceIn(-1.0, 1.0)))
    private fun atanDeg(x: Double) = rad2deg(atan(x))
    private fun atan2Deg(y: Double, x: Double) = rad2deg(kotlin.math.atan2(y, x))
    private fun fixAngle(a: Double): Double = ((a % 360.0) + 360.0) % 360.0
    private fun fixHour(h: Double): Double = ((h % 24.0) + 24.0) % 24.0
}
