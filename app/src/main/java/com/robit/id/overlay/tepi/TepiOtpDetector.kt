/*
 * Adapted from Tepi untuk Android (https://github.com/odlaver/tepi-android)
 * Copyright (c) 2026 R. Revaldo Vabiansyah (odlaver)
 * Licensed under the MIT License.
 */
package com.robit.id.overlay.tepi

import kotlin.math.abs

/**
 * Extracts 4-8 digit OTP / verification codes from notification text while
 * avoiding phone numbers, currency amounts, and standalone years.
 */
object TepiOtpDetector {
    private val keywords = Regex(
        "(?i)(otp|kode|code|c[oó]digo|verifikasi|verification|verify|token|passcode|one[- ]?time|2fa|autentikasi|authentication|aktivasi|activation)"
    )
    private val digits = Regex("(?<![\\d+])(?<!\\d[.,:/])(\\d{3}[- ]\\d{3}|\\d{4,8})(?!\\d|[.,:/]\\d|%)")
    private val money = Regex("(?i)(rp\\.?|idr|usd|\\$|€)\\s?[\\d.,]+")
    private val phone = Regex("(\\+?62|0)8\\d{2}[- ]?\\d{3,4}[- ]?\\d{3,4}")

    fun find(text: String): String? {
        if (text.isBlank() || !keywords.containsMatchIn(text)) return null
        val cleaned = phone.replace(money.replace(text, " "), " ")
        val keywordStarts = keywords.findAll(cleaned).map { it.range.first }.toList()
        if (keywordStarts.isEmpty()) return null
        var best: String? = null
        var bestGap = Int.MAX_VALUE
        for (match in digits.findAll(cleaned)) {
            val code = match.value.replace("-", "").replace(" ", "")
            if (code.length !in 4..8) continue
            val gap = keywordStarts.minOf { abs(it - match.range.first) }
            if (code.length == 4 && (code.startsWith("19") || code.startsWith("20")) && gap > 12) continue
            if (gap <= 90 && gap < bestGap) {
                best = code
                bestGap = gap
            }
        }
        return best
    }
}
