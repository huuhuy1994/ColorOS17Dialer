package com.example.coloros17dialer.core.util

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/** Nhãn nhóm theo ngày cho nhật ký cuộc gọi: "Hôm nay", "Hôm qua", hoặc "Thứ Hai, 15/12". */
object DayLabel {
    private fun startOfDay(ms: Long): Long = Calendar.getInstance().apply {
        timeInMillis = ms
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis

    fun label(timestampMs: Long, nowMs: Long = System.currentTimeMillis()): String {
        val days = Math.round((startOfDay(nowMs) - startOfDay(timestampMs)) / 86_400_000.0).toInt()
        if (days <= 0) return "Hôm nay"
        if (days == 1) return "Hôm qua"
        val sameYear = Calendar.getInstance().apply { timeInMillis = nowMs }.get(Calendar.YEAR) ==
            Calendar.getInstance().apply { timeInMillis = timestampMs }.get(Calendar.YEAR)
        val pattern = if (sameYear) "EEEE, dd/MM" else "EEEE, dd/MM/yyyy"
        return SimpleDateFormat(pattern, Locale("vi", "VN"))
            .format(Date(timestampMs))
            .replaceFirstChar { it.uppercase() }
    }
}
