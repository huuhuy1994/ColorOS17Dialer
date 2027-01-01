package com.example.coloros17dialer

import android.app.Application

class DialerApp : Application() {
    override fun onCreate() {
        super.onCreate()
        // Không tự cài bản mới khi đang có cuộc gọi
        com.example.coloros17dialer.core.update.AutoUpdate.setGate { (getSystemService(TELECOM_SERVICE) as? android.telecom.TelecomManager)?.let { runCatching { it.isInCall }.getOrDefault(false) } ?: false }
        com.example.coloros17dialer.core.update.AutoUpdate.start(this)
    }
}
