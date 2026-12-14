package com.example.coloros17dialer.service

import android.content.Intent
import android.os.Build
import android.telecom.Call
import android.telecom.InCallService
import com.example.coloros17dialer.core.data.TelecomRepository
import com.example.coloros17dialer.core.model.CallerTrustLevel
import com.example.coloros17dialer.core.spam.VietnamesePhoneClassifier
import com.example.coloros17dialer.ui.InCallActivity
import com.example.coloros17dialer.ui.PostCallTagActivity

class LiquidInCallService : InCallService() {

    private var trackedCall: Call? = null
    private var wasIncomingCall = false
    private var rawPhoneNumber = ""

    private val callCallback = object : Call.Callback() {
        override fun onStateChanged(call: Call, state: Int) {
            if (state == Call.STATE_ACTIVE && CallSessionBus.callConnectedAtMs == 0L) {
                CallSessionBus.callConnectedAtMs = System.currentTimeMillis()
            }
            CallSessionBus.notifyUpdated(call, state)
            if (state == Call.STATE_DISCONNECTED) {
                val dur = if (CallSessionBus.callConnectedAtMs > 0L) {
                    System.currentTimeMillis() - CallSessionBus.callConnectedAtMs
                } else 0L
                CallSessionBus.notifyEnded(rawPhoneNumber, dur, wasIncomingCall)
                maybeShowPostCallQuickTag()
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        CallSessionBus.inCallService = this
    }

    override fun onDestroy() {
        CallSessionBus.inCallService = null
        super.onDestroy()
    }

    override fun onCallAdded(call: Call) {
        super.onCallAdded(call)
        trackedCall?.unregisterCallback(callCallback)
        trackedCall = call
        CallSessionBus.activeCall = call
        CallSessionBus.callConnectedAtMs = 0L

        rawPhoneNumber = call.details?.handle?.schemeSpecificPart ?: ""
        val state = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) call.details.state else call.state
        wasIncomingCall = (state == Call.STATE_RINGING)
        if (state == Call.STATE_ACTIVE) {
            CallSessionBus.callConnectedAtMs = System.currentTimeMillis()
        }

        call.registerCallback(callCallback)
        CallSessionBus.notifyUpdated(call, state)

        val uiIntent = Intent(this, InCallActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }
        startActivity(uiIntent)
    }

    override fun onCallRemoved(call: Call) {
        super.onCallRemoved(call)
        call.unregisterCallback(callCallback)
        if (CallSessionBus.activeCall == call) {
            CallSessionBus.activeCall = null
        }
        CallSessionBus.notifyUpdated(null, Call.STATE_DISCONNECTED)
    }

    private fun maybeShowPostCallQuickTag() {
        val norm = VietnamesePhoneClassifier.normalizeNumber(rawPhoneNumber)
        if (norm.isEmpty()) return
        val assessment = TelecomRepository(this).evaluateNumber(rawPhoneNumber)
        if (assessment.trustLevel == CallerTrustLevel.NEUTRAL_UNKNOWN ||
            assessment.trustLevel == CallerTrustLevel.SUSPICIOUS_ANNOY
        ) {
            val tagIntent = Intent(this, PostCallTagActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                putExtra("raw_number", rawPhoneNumber)
            }
            try {
                startActivity(tagIntent)
            } catch (_: Throwable) {
            }
        }
    }
}
