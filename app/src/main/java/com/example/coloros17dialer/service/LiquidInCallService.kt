package com.example.coloros17dialer.service

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.telecom.Call
import android.telecom.InCallService
import com.example.coloros17dialer.core.data.TelecomRepository
import com.example.coloros17dialer.core.model.CallerTrustLevel
import com.example.coloros17dialer.core.spam.VietnamesePhoneClassifier
import com.example.coloros17dialer.core.storage.DialerPrefs
import com.example.coloros17dialer.core.voice.CallerVoiceAnnouncer
import com.example.coloros17dialer.ui.InCallActivity
import com.example.coloros17dialer.ui.PostCallTagActivity
import com.example.coloros17dialer.ui.glass.FloatingCallCapsuleController

class LiquidInCallService : InCallService() {

    private var trackedCall: Call? = null
    private var wasIncomingCall = false
    private var rawPhoneNumber = ""
    private var didVibrateConnect = false

    private lateinit var floatingCapsule: FloatingCallCapsuleController
    private val mainHandler = Handler(Looper.getMainLooper())

    private val callCallback = object : Call.Callback() {
        override fun onStateChanged(call: Call, state: Int) {
            if (state == Call.STATE_ACTIVE) {
                CallerVoiceAnnouncer.stop()
                if (CallSessionBus.callConnectedAtMs == 0L) {
                    CallSessionBus.callConnectedAtMs = System.currentTimeMillis()
                }
                if (!didVibrateConnect) {
                    didVibrateConnect = true
                    triggerCallConnectHaptic()
                }
            }
            CallSessionBus.notifyUpdated(call, state)
            if (state == Call.STATE_DISCONNECTED) {
                CallerVoiceAnnouncer.stop()
                hideFloatingCapsule()
                val dur = if (CallSessionBus.callConnectedAtMs > 0L) {
                    System.currentTimeMillis() - CallSessionBus.callConnectedAtMs
                } else 0L
                if (dur > 0L) triggerCallDisconnectHaptic()
                CallSessionBus.notifyEnded(rawPhoneNumber, dur, wasIncomingCall)
                maybeShowPostCallQuickTag()
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        floatingCapsule = FloatingCallCapsuleController(this)
        CallSessionBus.inCallService = this
    }

    override fun onDestroy() {
        CallerVoiceAnnouncer.stop()
        hideFloatingCapsule()
        CallSessionBus.inCallService = null
        super.onDestroy()
    }

    fun showFloatingCapsule(displayName: String) {
        mainHandler.post {
            if (::floatingCapsule.isInitialized) {
                floatingCapsule.show(displayName)
            }
        }
    }

    fun hideFloatingCapsule() {
        mainHandler.post {
            if (::floatingCapsule.isInitialized) {
                floatingCapsule.hide()
            }
        }
    }

    override fun onCallAdded(call: Call) {
        super.onCallAdded(call)
        trackedCall?.unregisterCallback(callCallback)
        trackedCall = call
        CallSessionBus.activeCall = call
        CallSessionBus.callConnectedAtMs = 0L
        didVibrateConnect = false

        rawPhoneNumber = call.details?.handle?.schemeSpecificPart ?: ""
        @Suppress("DEPRECATION")
        val state = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) call.details.state else call.state
        wasIncomingCall = (state == Call.STATE_RINGING)
        if (state == Call.STATE_ACTIVE) {
            CallSessionBus.callConnectedAtMs = System.currentTimeMillis()
        }

        call.registerCallback(callCallback)
        CallSessionBus.notifyUpdated(call, state)

        // Announce incoming caller name / spam alert via TTS (Headset-only by default for privacy)
        if (state == Call.STATE_RINGING) {
            val prefs = DialerPrefs(this)
            val assessment = CallSessionBus.lastScreenedAssessment?.takeIf {
                it.normalizedNumber.isNotEmpty() && rawPhoneNumber.contains(it.normalizedNumber.takeLast(6))
            } ?: TelecomRepository(this).evaluateNumber(rawPhoneNumber)
            CallerVoiceAnnouncer.announceIncoming(
                context = this,
                assessment = assessment,
                enabled = prefs.announceCallerVoice,
                headsetOnly = prefs.announceHeadsetOnly
            )
        }

        val uiIntent = Intent(this, InCallActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }
        startActivity(uiIntent)
    }

    override fun onCallRemoved(call: Call) {
        super.onCallRemoved(call)
        CallerVoiceAnnouncer.stop()
        hideFloatingCapsule()
        call.unregisterCallback(callCallback)
        if (CallSessionBus.activeCall == call) {
            CallSessionBus.activeCall = null
        }
        CallSessionBus.notifyUpdated(null, Call.STATE_DISCONNECTED)
    }

    private fun getVibrator(): Vibrator? = try {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            (getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
    } catch (_: Throwable) {
        null
    }

    private fun triggerCallConnectHaptic() {
        val prefs = DialerPrefs(this)
        if (!prefs.vibrateOnCallConnect) return
        try {
            val effect = VibrationEffect.createWaveform(
                longArrayOf(0L, 42L, 65L, 48L),
                intArrayOf(0, 175, 0, 220),
                -1
            )
            getVibrator()?.vibrate(effect)
        } catch (_: Throwable) {
        }
    }

    private fun triggerCallDisconnectHaptic() {
        val prefs = DialerPrefs(this)
        if (!prefs.vibrateOnCallConnect) return
        try {
            getVibrator()?.vibrate(VibrationEffect.createOneShot(32L, 120))
        } catch (_: Throwable) {
        }
    }

    private fun maybeShowPostCallQuickTag() {
        if (!DialerPrefs(this).postCallTagEnabled) return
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
