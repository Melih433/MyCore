package com.melih.mycore.data

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

object TimeFormatters {

    fun todayDateKey(nowMillis: Long = System.currentTimeMillis()): String {
        val df = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        return df.format(Date(nowMillis))
    }

    fun formatEtaMinutes(totalMinutes: Int): String {
        val safe = totalMinutes.coerceAtLeast(1)
        val hours = safe / 60
        val mins = safe % 60
        return when {
            hours > 0 && mins > 0 -> "$hours sa $mins dk"
            hours > 0 -> "$hours sa"
            else -> "$mins dk"
        }
    }

    fun parseBatteryAge(rawDate: String?): Pair<String, Float>? {
        if (rawDate.isNullOrBlank()) return null
        val digits = rawDate.filter { it.isDigit() }
        if (digits.length != 8) return null
        val year = digits.substring(0, 4).toIntOrNull() ?: return null
        val month = digits.substring(4, 6).toIntOrNull() ?: return null
        val day = digits.substring(6, 8).toIntOrNull() ?: return null
        if (year !in 2015..2035 || month !in 1..12 || day !in 1..31) return null

        val startCal = Calendar.getInstance().apply {
            set(year, month - 1, day, 0, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val diffMs = System.currentTimeMillis() - startCal.timeInMillis
        if (diffMs < 0L) return null

        val totalDays = (diffMs / 86_400_000L).toInt()
        val yearsFloat = totalDays / 365.25f
        val years = totalDays / 365
        val months = (totalDays % 365) / 30
        val label = when {
            years > 0 && months > 0 -> "$years yıl $months ay"
            years > 0 -> "$years yıl"
            months > 0 -> "$months ay"
            else -> "$totalDays gün"
        }
        return label to yearsFloat
    }
}
