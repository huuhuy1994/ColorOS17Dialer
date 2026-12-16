package com.example.coloros17dialer.core.reminder

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import com.example.coloros17dialer.service.CallBackReminderReceiver

/**
 * Smart Call-Back Reminder Scheduler (15 min / 30 min / 1 hr).
 * Uses AlarmManager.setAndAllowWhileIdle() so it works reliably across Android 10-16
 * without requiring special SCHEDULE_EXACT_ALARM permissions.
 */
object CallBackReminderScheduler {

    const val EXTRA_NUMBER = "cb_number"
    const val EXTRA_DISPLAY_NAME = "cb_display_name"
    const val EXTRA_REQ_CODE = "cb_req_code"

    fun computeTriggerTimeMs(nowMs: Long, delayMinutes: Int): Long =
        nowMs + delayMinutes.coerceIn(1, 1440) * 60_000L

    fun scheduleReminder(
        context: Context,
        rawNumber: String,
        displayName: String,
        delayMinutes: Int
    ): Boolean {
        val cleanNum = rawNumber.trim()
        if (cleanNum.isEmpty()) return false
        return try {
            val am = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return false
            val reqCode = (cleanNum.hashCode() and 0x0FFFFFFF) + delayMinutes
            val intent = Intent(context, CallBackReminderReceiver::class.java).apply {
                putExtra(EXTRA_NUMBER, cleanNum)
                putExtra(EXTRA_DISPLAY_NAME, displayName.ifBlank { cleanNum })
                putExtra(EXTRA_REQ_CODE, reqCode)
            }
            val pi = PendingIntent.getBroadcast(
                context,
                reqCode,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val triggerAt = computeTriggerTimeMs(System.currentTimeMillis(), delayMinutes)
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pi)
            true
        } catch (_: Throwable) {
            false
        }
    }
}
