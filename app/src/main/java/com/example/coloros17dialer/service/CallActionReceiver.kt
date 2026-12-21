package com.example.coloros17dialer.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Nhận thao tác từ thông báo cuộc gọi đang diễn ra (hiện chỉ có Kết thúc). */
class CallActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == ACTION_HANGUP) {
            CallSessionBus.declineOrDisconnect()
        }
    }

    companion object {
        const val ACTION_HANGUP = "com.example.coloros17dialer.action.HANGUP_CALL"
    }
}
