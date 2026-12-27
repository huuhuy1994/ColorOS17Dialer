package com.example.coloros17dialer.core.util

import java.util.Locale

/** "05:09" hoặc "1:02:07" khi cuộc gọi hay bản ghi dài hơn một giờ. */
fun formatCallDuration(durationMs: Long): String {
    val total = (durationMs / 1000L).coerceAtLeast(0L)
    val h = total / 3600L
    val m = total / 60L % 60L
    val s = total % 60L
    return if (h > 0L) {
        String.format(Locale.US, "%d:%02d:%02d", h, m, s)
    } else {
        String.format(Locale.US, "%02d:%02d", m, s)
    }
}
