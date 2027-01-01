package com.example.coloros17dialer.core.util

import java.util.Calendar

/** Thời điểm cuộc gọi bằng tiếng Việt, không phụ thuộc ngôn ngữ của máy. */
object CallTimeText {
    fun ago(atMs: Long, nowMs: Long): String {
        val minutes = ((nowMs - atMs) / 60_000L).coerceAtLeast(0L)
        if (minutes < 1) return "Vừa xong"
        if (minutes < 60) return "$minutes phút trước"
        val at = Calendar.getInstance().apply { timeInMillis = atMs }
        val now = Calendar.getInstance().apply { timeInMillis = nowMs }
        val clock = "%d:%02d".format(at.get(Calendar.HOUR_OF_DAY), at.get(Calendar.MINUTE))
        val days = dayNumber(now) - dayNumber(at)
        return when {
            days == 0L -> if (minutes < 12 * 60) "${minutes / 60} giờ trước" else "Hôm nay $clock"
            days == 1L -> "Hôm qua $clock"
            days < 7L -> "$days ngày trước"
            at.get(Calendar.YEAR) == now.get(Calendar.YEAR) -> "${at.get(Calendar.DAY_OF_MONTH)}/${at.get(Calendar.MONTH) + 1}"
            else -> "${at.get(Calendar.DAY_OF_MONTH)}/${at.get(Calendar.MONTH) + 1}/${at.get(Calendar.YEAR)}"
        }
    }

    private fun dayNumber(c: Calendar): Long =
        Math.floorDiv(c.timeInMillis + c.get(Calendar.ZONE_OFFSET) + c.get(Calendar.DST_OFFSET), 86_400_000L)
}
