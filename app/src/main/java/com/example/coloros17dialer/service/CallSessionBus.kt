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
    val allCalls = CopyOnWriteArrayList<Call>()
    var activeCall: Call? = null
    var lastScreenedAssessment: CallerAssessment? = null
    var callConnectedAtMs: Long = 0L
    var isInCallUiVisible: Boolean = false
    var pendingAutoRedialNumber: String? = null

    private val listeners = CopyOnWriteArrayList<Listener>()

    fun addListener(l: Listener) {
        listeners.addIfAbsent(l)
    }

    fun removeListener(l: Listener) {
        listeners.remove(l)
    }

    fun getStateOf(c: Call?): Int {
        if (c == null) return Call.STATE_DISCONNECTED
        @Suppress("DEPRECATION")
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) c.details.state else c.state
    }

    fun getSecondaryCall(): Call? {
        val primary = activeCall
        return allCalls.firstOrNull { it != primary && getStateOf(it) != Call.STATE_DISCONNECTED }
    }

    fun canMergeConference(): Boolean {
        val primary = activeCall ?: return false
        val secondary = getSecondaryCall() ?: return false
        return primary.conferenceableCalls.contains(secondary) || secondary.conferenceableCalls.contains(primary)
    }

    fun notifyUpdated(call: Call?, state: Int) {
        for (l in listeners) l.onCallUpdated(call, state)
    }

    fun notifyEnded(rawNumber: String, durationMs: Long, wasIncoming: Boolean) {
        for (l in listeners) l.onCallEnded(rawNumber, durationMs, wasIncoming)
    }

    /** Cập nhật cờ hiển thị màn hình gọi và làm mới thông báo cuộc gọi đang diễn ra. */
    fun updateInCallUiVisible(visible: Boolean) {
        if (isInCallUiVisible == visible) return
        isInCallUiVisible = visible
        inCallService?.refreshOngoingNotification()
    }

    fun hasLiveCall(): Boolean = allCalls.any {
        val s = getStateOf(it)
        s != Call.STATE_DISCONNECTED && s != Call.STATE_RINGING
    }

    @Volatile
    var lastCapsuleLabel: String = "Đang gọi"

    /** Màn hình chính đang ở trước: lúc này đã có thanh "Đang gọi", không hiện viên thuốc nổi. */
    @Volatile
    var isMainUiVisible: Boolean = false

    fun showFloatingCapsule(displayName: String) {
        lastCapsuleLabel = displayName
        inCallService?.showFloatingCapsule(displayName)
    }

    fun hideFloatingCapsule() {
        inCallService?.hideFloatingCapsule()
    }

    fun hideHeadsUpBanner() {
        inCallService?.hideHeadsUpBanner()
    }

    fun answerCall(target: Call? = activeCall) {
        CallerVoiceAnnouncer.stop()
        hideHeadsUpBanner()
        target?.answer(VideoProfile.STATE_AUDIO_ONLY)
    }

    fun declineOrDisconnect(target: Call? = activeCall) {
        CallerVoiceAnnouncer.stop()
        hideHeadsUpBanner()
        val c = target ?: return
        val state = getStateOf(c)
        if (state == Call.STATE_RINGING) {
            c.reject(false, null)
        } else {
            c.disconnect()
        }
    }

    fun swapCalls() {
        val primary = activeCall ?: return
        val secondary = getSecondaryCall() ?: return
        val secState = getStateOf(secondary)
        try {
            if (secState == Call.STATE_RINGING) {
                primary.hold()
                secondary.answer(VideoProfile.STATE_AUDIO_ONLY)
            } else if (secState == Call.STATE_HOLDING) {
                secondary.unhold()
            } else {
                primary.hold()
            }
            activeCall = secondary
            notifyUpdated(secondary, getStateOf(secondary))
        } catch (_: Throwable) {
        }
    }

    fun mergeConference(): Boolean {
        val primary = activeCall ?: return false
        val secondary = getSecondaryCall() ?: return false
        return try {
            primary.conference(secondary)
            true
        } catch (_: Throwable) {
            false
        }
    }

    fun rejectWithSmsMessage(message: String) {
        CallerVoiceAnnouncer.stop()
        hideHeadsUpBanner()
        val c = activeCall ?: return
        val state = getStateOf(c)
        if (state == Call.STATE_RINGING) {
            c.reject(true, message)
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
