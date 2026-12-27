package com.example.coloros17dialer.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.telecom.TelecomManager

/**
 * Hệ thống giao việc báo cuộc gọi nhỡ cho ứng dụng gọi mặc định qua sự kiện này.
 * Có bộ nhận này thì máy không hiện thêm thông báo nhỡ của riêng hệ thống (tránh bị hai thông báo).
 */
class MissedCallReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != TelecomManager.ACTION_SHOW_MISSED_CALLS_NOTIFICATION) return
        val count = intent.getIntExtra(TelecomManager.EXTRA_NOTIFICATION_COUNT, 0)
        val number = intent.getStringExtra(TelecomManager.EXTRA_NOTIFICATION_PHONE_NUMBER)
        when {
            count <= 0 -> MissedCallNotifier.clearAll(context)
            !number.isNullOrBlank() -> MissedCallNotifier.notifyMissedCall(context, number)
            else -> MissedCallNotifier.notifySummaryOnly(context, count)
        }
    }
}
