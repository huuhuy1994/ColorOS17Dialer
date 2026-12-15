package com.example.coloros17dialer.service

import android.content.Context
import android.media.AudioManager
import android.os.Build
import android.telecom.Call
import android.telecom.CallAudioState
import android.telecom.VideoProfile
import com.example.coloros17dialer.core.model.CallerAssessment
import com.example.coloros17dialer.core.voice.CallerVoiceAnnouncer
import java.util.concurrent.CopyOnWriteArrayList

object CallSessionBus {

    interface Listener {
        fun onCallUpdated(call: Call?, state: Int)
        fun onCallEnded(rawNumber: String, durationMs: Long, wasIncoming: Boolean)
    }

    var inCallService: LiquidInCallService? = null
    var activeCall: Call? = null
    var lastScreenedAssessment: CallerAssessment? = null
    var callConnectedAtMs: Long = 0L
    var isInCallUiVisible: Boolean = false

    private val listeners = CopyOnWriteArrayList<Listener>()

    fun addListener(l: Listener) {
        listeners.addIfAbsent(l)
    }

    fun removeListener(l: Listener) {
        listeners.remove(l)
    }

    fun notifyUpdated(call: Call?, state: Int) {
        for (l in listeners) l.onCallUpdated(call, state)
    }

    fun notifyEnded(rawNumber: String, durationMs: Long, wasIncoming: Boolean) {
        for (l in listeners) l.onCallEnded(rawNumber, durationMs, wasIncoming)
    }

    fun showFloatingCapsule(displayName: String) {
        inCallService?.showFloatingCapsule(displayName)
    }

    fun hideFloatingCapsule() {
        inCallService?.hideFloatingCapsule()
    }

    fun answerCall() {
        CallerVoiceAnnouncer.stop()
        activeCall?.answer(VideoProfile.STATE_AUDIO_ONLY)
    }

    fun declineOrDisconnect() {
        CallerVoiceAnnouncer.stop()
        val c = activeCall ?: return
        @Suppress("DEPRECATION")
        val state = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) c.details.state else c.state
        if (state == Call.STATE_RINGING) {
            c.reject(false, null)
        } else {
            c.disconnect()
        }
    }

    fun toggleMute(context: Context, mute: Boolean) {
        inCallService?.setMuted(mute)
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        am?.isMicrophoneMute = mute
    }

    fun setSpeakerphone(context: Context, enabled: Boolean) {
        val route = if (enabled) CallAudioState.ROUTE_SPEAKER else CallAudioState.ROUTE_WIRED_OR_EARPIECE
        @Suppress("DEPRECATION")
        inCallService?.setAudioRoute(route)
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        @Suppress("DEPRECATION")
        am?.isSpeakerphoneOn = enabled
    }

    fun toggleHold(hold: Boolean) {
        val c = activeCall ?: return
        if (hold) c.hold() else c.unhold()
    }

    fun playDtmf(digit: Char) {
        val c = activeCall ?: return
        c.playDtmfTone(digit)
        c.stopDtmfTone()
    }
}
