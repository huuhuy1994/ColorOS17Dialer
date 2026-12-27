package com.example.coloros17dialer.service

import android.app.KeyguardManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import androidx.core.app.NotificationCompat
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.Settings
import android.telecom.Call
import android.telecom.DisconnectCause
import android.telecom.InCallService
import com.example.coloros17dialer.core.data.TelecomRepository
import com.example.coloros17dialer.core.model.CallerTrustLevel
import com.example.coloros17dialer.core.spam.VietnamesePhoneClassifier
import com.example.coloros17dialer.core.storage.DialerPrefs
import com.example.coloros17dialer.core.voice.CallerVoiceAnnouncer
import com.example.coloros17dialer.ui.InCallActivity
import com.example.coloros17dialer.ui.MainDialerActivity
import com.example.coloros17dialer.ui.PostCallTagActivity
import com.example.coloros17dialer.ui.glass.FloatingCallCapsuleController
import com.example.coloros17dialer.ui.glass.IncomingHeadsUpBannerController
import java.util.concurrent.ConcurrentHashMap

class LiquidInCallService : InCallService() {

    private val incomingFlags = ConcurrentHashMap<Call, Boolean>()
    private val connectedFlags = ConcurrentHashMap<Call, Boolean>()
    private val dialedAtMsMap = ConcurrentHashMap<Call, Long>()
    private val rawNumberMap = ConcurrentHashMap<Call, String>()

    private lateinit var floatingCapsule: FloatingCallCapsuleController
    private lateinit var headsUpBanner: IncomingHeadsUpBannerController
    private val mainHandler = Handler(Looper.getMainLooper())

    private val callCallback = object : Call.Callback() {
        override fun onStateChanged(call: Call, state: Int) {
            if (state == Call.STATE_ACTIVE) {
                CallerVoiceAnnouncer.stop()
                hideHeadsUpBanner()
                CallSessionBus.activeCall = call
                if (CallSessionBus.callConnectedAtMs == 0L) {
                    CallSessionBus.callConnectedAtMs = System.currentTimeMillis()
                }
                if (connectedFlags[call] != true) {
                    connectedFlags[call] = true
                    triggerCallConnectHaptic()
                }
            }
            CallSessionBus.notifyUpdated(CallSessionBus.activeCall ?: call, state)
            refreshOngoingNotification()

            if (state == Call.STATE_DISCONNECTED) {
                CallerVoiceAnnouncer.stop()
                hideHeadsUpBanner()
                val rawNum = rawNumberMap[call] ?: ""
                val wasIncoming = incomingFlags[call] == true
                val wasConnected = connectedFlags[call] == true
                val dialAgeMs = System.currentTimeMillis() - (dialedAtMsMap[call] ?: 0L)
                val dur = if (wasConnected && CallSessionBus.callConnectedAtMs > 0L) {
                    System.currentTimeMillis() - CallSessionBus.callConnectedAtMs
                } else 0L

                if (dur > 0L) triggerCallDisconnectHaptic()

                // Missed-call notification: incoming, never connected, and the
                // system reports MISSED (user-rejected calls stay silent).
                if (wasIncoming && !wasConnected && rawNum.isNotEmpty() &&
                    call.details?.disconnectCause?.code == DisconnectCause.MISSED
                ) {
                    MissedCallNotifier.notifyMissedCall(this@LiquidInCallService, rawNum)
                }

                // Auto-Redial on Busy: Outgoing call failed / busy before connecting!
                val prefs = DialerPrefs(this@LiquidInCallService)
                if (!wasIncoming && !wasConnected && rawNum.isNotEmpty() && dialAgeMs >= 800L && prefs.autoRedialEnabled &&
                    call.details?.disconnectCause?.code == DisconnectCause.BUSY
                ) {
                    CallSessionBus.pendingAutoRedialNumber = rawNum
                    try {
                        startActivity(Intent(this@LiquidInCallService, MainDialerActivity::class.java).apply {
                            action = MainDialerActivity.ACTION_AUTO_REDIAL_PROMPT
                            putExtra(MainDialerActivity.EXTRA_AUTO_REDIAL_NUMBER, rawNum)
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                        })
                    } catch (_: Throwable) {
                    }
                }

                // Switch activeCall cleanly if a secondary call is still alive!
                val remaining = CallSessionBus.allCalls.firstOrNull {
                    it != call && CallSessionBus.getStateOf(it) != Call.STATE_DISCONNECTED
                }
                if (remaining != null) {
                    CallSessionBus.activeCall = remaining
                    CallSessionBus.notifyUpdated(remaining, CallSessionBus.getStateOf(remaining))
                } else {
                    hideFloatingCapsule()
                    CallSessionBus.callConnectedAtMs = 0L
                    CallSessionBus.notifyEnded(rawNum, dur, wasIncoming)
                    if (wasIncoming) maybeShowPostCallQuickTag(rawNum)
                }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        floatingCapsule = FloatingCallCapsuleController(this)
        headsUpBanner = IncomingHeadsUpBannerController(this)
        CallSessionBus.inCallService = this
    }

    override fun onDestroy() {
        (getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager)?.cancel(ONGOING_NOTIFICATION_ID)
        CallerVoiceAnnouncer.stop()
        hideFloatingCapsule()
        hideHeadsUpBanner()
        CallSessionBus.inCallService = null
        super.onDestroy()
    }

    /**
     * Hiện thông báo "Đang gọi" khi có cuộc gọi đang diễn ra mà màn hình gọi không mở
     * (ví dụ sau khi vuốt quay lại). Chạm để quay lại cuộc gọi, có nút Kết thúc.
     */
    fun refreshOngoingNotification() {
        mainHandler.post {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return@post
            val live = CallSessionBus.allCalls.filter {
                val st = CallSessionBus.getStateOf(it)
                st != Call.STATE_DISCONNECTED && st != Call.STATE_RINGING
            }
            if (live.isEmpty() || CallSessionBus.isInCallUiVisible) {
                nm.cancel(ONGOING_NOTIFICATION_ID)
                return@post
            }
            if (nm.getNotificationChannel(ONGOING_CHANNEL_ID) == null) {
                nm.createNotificationChannel(
                    NotificationChannel(ONGOING_CHANNEL_ID, "Cuộc gọi đang diễn ra", NotificationManager.IMPORTANCE_LOW).apply {
                        setShowBadge(false)
                    }
                )
            }
            val primary = CallSessionBus.activeCall?.takeIf { it in live } ?: live.first()
            val raw = rawNumberMap[primary].orEmpty()
            val label = try {
                if (raw.isEmpty()) "Cuộc gọi" else TelecomRepository(this).evaluateNumber(raw).let {
                    if (it.categoryLabel.isNotBlank() && it.trustLevel == CallerTrustLevel.CONTACT) it.categoryLabel else it.displayNumber
                }
            } catch (_: Throwable) {
                raw.ifEmpty { "Cuộc gọi" }
            }
            val connectedAt = CallSessionBus.callConnectedAtMs
            val openPi = PendingIntent.getActivity(
                this, 0,
                Intent(this, InCallActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val hangupPi = PendingIntent.getBroadcast(
                this, 1,
                Intent(this, CallActionReceiver::class.java).setAction(CallActionReceiver.ACTION_HANGUP),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val builder = NotificationCompat.Builder(this, ONGOING_CHANNEL_ID)
                .setSmallIcon(com.example.coloros17dialer.R.drawable.ic_phone_filled)
                .setContentTitle("Đang gọi · $label")
                .setContentText(if (connectedAt > 0L) "Chạm để quay lại cuộc gọi" else "Đang kết nối… Chạm để quay lại")
                .setCategory(NotificationCompat.CATEGORY_CALL)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setContentIntent(openPi)
                .addAction(com.example.coloros17dialer.R.drawable.ic_phone_filled, "Kết thúc", hangupPi)
            if (connectedAt > 0L) {
                builder.setShowWhen(true).setWhen(connectedAt).setUsesChronometer(true)
            }
            try {
                nm.notify(ONGOING_NOTIFICATION_ID, builder.build())
            } catch (_: Throwable) {
            }
        }
    }

    fun showFloatingCapsule(displayName: String) {
        mainHandler.post {
            if (::floatingCapsule.isInitialized) floatingCapsule.show(displayName)
        }
    }

    fun hideFloatingCapsule() {
        mainHandler.post {
            if (::floatingCapsule.isInitialized) floatingCapsule.hide()
        }
    }

    fun hideHeadsUpBanner() {
        mainHandler.post {
            if (::headsUpBanner.isInitialized) headsUpBanner.hide()
        }
    }

    override fun onCallAdded(call: Call) {
        super.onCallAdded(call)
        CallSessionBus.allCalls.addIfAbsent(call)
        val rawNum = call.details?.handle?.schemeSpecificPart ?: ""
        rawNumberMap[call] = rawNum
        val state = CallSessionBus.getStateOf(call)
        val isIncoming = (state == Call.STATE_RINGING)
        incomingFlags[call] = isIncoming
        connectedFlags[call] = (state == Call.STATE_ACTIVE)
        dialedAtMsMap[call] = System.currentTimeMillis()

        // If no primary call yet (or this is the first call), make it activeCall
        if (CallSessionBus.activeCall == null || CallSessionBus.getStateOf(CallSessionBus.activeCall) == Call.STATE_DISCONNECTED) {
            CallSessionBus.activeCall = call
            CallSessionBus.callConnectedAtMs = if (state == Call.STATE_ACTIVE) System.currentTimeMillis() else 0L
        }

        call.registerCallback(callCallback)
        CallSessionBus.notifyUpdated(CallSessionBus.activeCall, CallSessionBus.getStateOf(CallSessionBus.activeCall))
        refreshOngoingNotification()

        val prefs = DialerPrefs(this)
        val repo = TelecomRepository(this)
        val assessment = CallSessionBus.lastScreenedAssessment?.takeIf {
            it.normalizedNumber.isNotEmpty() && rawNum.contains(it.normalizedNumber.takeLast(6))
        } ?: repo.evaluateNumber(rawNum)

        if (isIncoming) {
            CallerVoiceAnnouncer.announceIncoming(
                context = this,
                assessment = assessment,
                enabled = prefs.announceCallerVoice,
                headsetOnly = prefs.announceHeadsetOnly
            )
        }

        // Route: Show compact Heads-Up Liquid Glass Banner if user is actively unlocked in another app!
        val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager
        val km = getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
        val isUnlockedInteractive = (pm?.isInteractive == true) && (km?.isKeyguardLocked == false)
        val hasSecondary = CallSessionBus.allCalls.size > 1

        if (isIncoming && !hasSecondary && !CallSessionBus.isInCallUiVisible &&
            isUnlockedInteractive && prefs.headsUpIncomingBannerEnabled && Settings.canDrawOverlays(this)
        ) {
            val preCtx = repo.buildPreCallContextSummary(rawNum)
            mainHandler.post {
                val shown = headsUpBanner.show(assessment, preCtx)
                if (!shown) launchFullInCallUi()
            }
        } else {
            launchFullInCallUi()
        }
    }

    private fun launchFullInCallUi() {
        val uiIntent = Intent(this, InCallActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }
        try {
            startActivity(uiIntent)
        } catch (_: Throwable) {
        }
    }

    override fun onCallRemoved(call: Call) {
        super.onCallRemoved(call)
        call.unregisterCallback(callCallback)
        CallSessionBus.allCalls.remove(call)
        incomingFlags.remove(call)
        connectedFlags.remove(call)
        dialedAtMsMap.remove(call)
        rawNumberMap.remove(call)

        if (CallSessionBus.activeCall == call) {
            CallSessionBus.activeCall = CallSessionBus.allCalls.firstOrNull {
                CallSessionBus.getStateOf(it) != Call.STATE_DISCONNECTED
            }
        }
        val next = CallSessionBus.activeCall
        refreshOngoingNotification()
        if (next == null) {
            CallerVoiceAnnouncer.stop()
            hideFloatingCapsule()
            hideHeadsUpBanner()
            CallSessionBus.notifyUpdated(null, Call.STATE_DISCONNECTED)
        } else {
            CallSessionBus.notifyUpdated(next, CallSessionBus.getStateOf(next))
        }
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

    private fun maybeShowPostCallQuickTag(rawNum: String) {
        if (!DialerPrefs(this).postCallTagEnabled) return
        val norm = VietnamesePhoneClassifier.normalizeNumber(rawNum)
        if (norm.isEmpty()) return
        val assessment = TelecomRepository(this).evaluateNumber(rawNum)
        if (assessment.trustLevel == CallerTrustLevel.NEUTRAL_UNKNOWN ||
            assessment.trustLevel == CallerTrustLevel.SUSPICIOUS_ANNOY
        ) {
            val tagIntent = Intent(this, PostCallTagActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                putExtra("raw_number", rawNum)
            }
            try {
                startActivity(tagIntent)
            } catch (_: Throwable) {
            }
        }
    }

    private companion object {
        const val ONGOING_CHANNEL_ID = "ongoing_call"
        const val ONGOING_NOTIFICATION_ID = 7101
    }
}
