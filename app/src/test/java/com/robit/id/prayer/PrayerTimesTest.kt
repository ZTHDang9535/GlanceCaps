package com.robit.id.prayer

import org.junit.Assert.assertTrue
import org.junit.Test

class PrayerTimesTest {

    @Test
    fun cianjurDec26_orderAndAsrAfternoonRange() {
        val schedule = PrayerTimes.calculate(
            year = 2026,
            month = 12,
            day = 26,
            lat = -6.82,
            lon = 107.14,
            tzHours = 7.0,
            dayKey = 2026360,
            city = "Cianjur"
        )
        val byName = schedule.prayers.associateBy { it.name }
        val subuh = byName.getValue("Subuh").minutesOfDay
        val dzuhur = byName.getValue("Dzuhur").minutesOfDay
        val ashar = byName.getValue("Ashar").minutesOfDay
        val maghrib = byName.getValue("Maghrib").minutesOfDay
        val isya = byName.getValue("Isya").minutesOfDay

        // Strictly ordered: Subuh < Dzuhur < Ashar < Maghrib < Isya
        assertTrue("Expected Subuh ($subuh) < Dzuhur ($dzuhur)", subuh < dzuhur)
        assertTrue("Expected Dzuhur ($dzuhur) < Ashar ($ashar)", dzuhur < ashar)
        assertTrue("Expected Ashar ($ashar) < Maghrib ($maghrib)", ashar < maghrib)
        assertTrue("Expected Maghrib ($maghrib) < Isya ($isya)", maghrib < isya)

        // Ashar must be in afternoon range 14:30 (870) .. 16:00 (960)
        assertTrue(
            "Expected Ashar (${byName.getValue("Ashar").timeText}) between 14:30 and 16:00",
            ashar in (14 * 60 + 30)..(16 * 60)
        )
    }
}
