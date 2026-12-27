package com.example.coloros17dialer.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.telecom.Call
import com.example.coloros17dialer.core.data.TelecomRepository
import com.example.coloros17dialer.core.record.CallRecorder

/** Nhận thao tác từ các thông báo cuộc gọi: Kết thúc, Từ chối, Dừng ghi âm và Gọi lại. */
class CallActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            ACTION_HANGUP -> CallSessionBus.declineOrDisconnect()
            ACTION_DECLINE -> {
                val ringing = CallSessionBus.allCalls.firstOrNull {
                    CallSessionBus.getStateOf(it) == Call.STATE_RINGING
                }
                if (ringing != null) CallSessionBus.declineOrDisconnect(ringing)
            }
            ACTION_STOP_RECORDING -> CallRecorder.stop()
            ACTION_CALL_BACK -> {
                val number = intent.getStringExtra(EXTRA_NUMBER).orEmpty()
                if (number.isNotBlank()) {
                    MissedCallNotifier.clearAll(context)
                    TelecomRepository(context).placeCall(number)
                }
            }
        }
    }

    companion object {
        const val ACTION_HANGUP = "com.example.coloros17dialer.action.HANGUP_CALL"
        const val ACTION_DECLINE = "com.example.coloros17dialer.action.DECLINE_CALL"
        const val ACTION_STOP_RECORDING = "com.example.coloros17dialer.action.STOP_RECORDING"
        const val ACTION_CALL_BACK = "com.example.coloros17dialer.action.CALL_BACK"
        const val EXTRA_NUMBER = "number"
    }
}
