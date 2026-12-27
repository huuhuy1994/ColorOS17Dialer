package com.example.coloros17dialer.service

import android.app.KeyguardManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.Settings
import android.telecom.Call
import android.telecom.CallAudioState
import android.telecom.DisconnectCause
import android.telecom.InCallService
import androidx.core.app.NotificationCompat
import com.example.coloros17dialer.R
import com.example.coloros17dialer.core.data.TelecomRepository
import com.example.coloros17dialer.core.model.CallerTrustLevel
import com.example.coloros17dialer.core.record.CallRecorder
import com.example.coloros17dialer.core.spam.VietnamesePhoneClassifier
import com.example.coloros17dialer.core.storage.DialerPrefs
import com.example.coloros17dialer.core.util.DialCodes
import com.example.coloros17dialer.core.util.formatCallDuration
import com.example.coloros17dialer.core.voice.CallerVoiceAnnouncer
import com.example.coloros17dialer.ui.InCallActivity
import com.example.coloros17dialer.ui.MainDialerActivity
import com.example.coloros17dialer.ui.PostCallTagActivity
import com.example.coloros17dialer.ui.glass.FloatingCallCapsuleController
import com.example.coloros17dialer.ui.glass.IncomingHeadsUpBannerController
import java.util.concurrent.ConcurrentHashMap

class LiquidInCallService : InCallService() {

    /** Thông tin riêng của từng cuộc gọi, không dùng chung để hai cuộc gọi không lẫn số liệu. */
    private class CallInfo(val rawNumber: String, val isIncoming: Boolean) {
        val addedAtMs: Long = System.currentTimeMillis()
        var ended = false
        var label: String? = null

        /** Mã dịch vụ kiểu *101# do hệ thống trả lời bằng hộp thoại riêng, không cần mở màn hình gọi. */
        val isServiceCode: Boolean = !isIncoming && rawNumber.endsWith("#")
        var uiDeferred = isServiceCode
    }

    private val infos = ConcurrentHashMap<Call, CallInfo>()

    private lateinit var floatingCapsule: FloatingCallCapsuleController
    private lateinit var headsUpBanner: IncomingHeadsUpBannerController
    private val mainHandler = Handler(Looper.getMainLooper())
    private var proximityLock: PowerManager.WakeLock? = null

    /** Kiểm tra lại trong lúc đổ chuông: thẻ nổi sẽ không thấy được nếu người dùng vừa khóa máy. */
    private val ringingFallback = object : Runnable {
        override fun run() {
            refreshNotifications()
            val ringing = CallSessionBus.allCalls.any { CallSessionBus.getStateOf(it) == Call.STATE_RINGING }
            if (ringing) mainHandler.postDelayed(this, RINGING_RECHECK_MS)
        }
    }

    private val callCallback = object : Call.Callback() {
        override fun onStateChanged(call: Call, state: Int) {
            val info = infos[call]
            if (info?.uiDeferred == true && (state == Call.STATE_DIALING || state == Call.STATE_ACTIVE)) {
                info.uiDeferred = false
                launchFullInCallUi()
            }
            if (state == Call.STATE_ACTIVE) onCallConnected(call)
            if (state == Call.STATE_DISCONNECTED) {
                handleCallEnded(call)
            } else {
                publishState()
            }
        }

        override fun onDetailsChanged(call: Call, details: Call.Details) = publishSoon()

        override fun onParentChanged(call: Call, parent: Call?) = publishSoon()

        override fun onChildrenChanged(call: Call, children: MutableList<Call>?) = publishSoon()

        override fun onConferenceableCallsChanged(call: Call, conferenceableCalls: MutableList<Call>?) =
            publishSoon()

        override fun onPostDialWait(call: Call, remainingPostDialSequence: String?) {
            CallSessionBus.notifyPostDialWait(call, remainingPostDialSequence.orEmpty())
        }
    }

    override fun onCreate() {
        super.onCreate()
        floatingCapsule = FloatingCallCapsuleController(this)
        headsUpBanner = IncomingHeadsUpBannerController(this)
        CallSessionBus.inCallService = this
    }

    override fun onDestroy() {
        mainHandler.removeCallbacks(ringingFallback)
        mainHandler.removeCallbacks(coalescedPublish)
        notificationManager()?.let {
            it.cancel(ONGOING_NOTIFICATION_ID)
            it.cancel(RINGING_NOTIFICATION_ID)
        }
        CallerVoiceAnnouncer.stop()
        for (c in infos.keys) CallRecorder.stopFor(c)
        releaseProximity()
        if (::floatingCapsule.isInitialized) floatingCapsule.hide()
        if (::headsUpBanner.isInitialized) headsUpBanner.hide()
        infos.clear()
        // Dịch vụ có thể bị hủy khi còn sót cuộc gọi đã chết; không giữ lại để màn hình không báo nhầm.
        for (c in CallSessionBus.allCalls.toList()) CallSessionBus.forget(c)
        if (CallSessionBus.inCallService === this) CallSessionBus.inCallService = null
        super.onDestroy()
    }

    // ---- vòng đời cuộc gọi ------------------------------------------------------------------

    override fun onCallAdded(call: Call) {
        super.onCallAdded(call)
        CallSessionBus.allCalls.addIfAbsent(call)
        val state = CallSessionBus.getStateOf(call)
        val rawNum = DialCodes.withoutPostDial(call.details?.handle?.schemeSpecificPart ?: "")
        val isIncoming = state == Call.STATE_RINGING
        infos[call] = CallInfo(rawNum, isIncoming)
        call.registerCallback(callCallback)
        CallRecorder.onCallAdded(this)
        if (state == Call.STATE_ACTIVE) onCallConnected(call)
        publishState()

        if (!isIncoming) {
            if (infos[call]?.uiDeferred != true) launchFullInCallUi()
            return
        }
        try {
            presentIncoming(call, rawNum)
        } catch (_: Throwable) {
            // Dù tra cứu số bị lỗi thì cuộc gọi vẫn phải hiện lên.
            launchFullInCallUi()
        }
        // Nếu hệ thống không cho mở màn hình gọi thì vẫn còn thông báo có nút Nghe / Từ chối.
        mainHandler.removeCallbacks(ringingFallback)
        mainHandler.postDelayed(ringingFallback, RINGING_FALLBACK_DELAY_MS)
    }

    private fun presentIncoming(call: Call, rawNum: String) {
        val prefs = DialerPrefs(this)
        val repo = TelecomRepository(this)
        val assessment = CallSessionBus.screenedAssessmentFor(rawNum) ?: repo.evaluateNumber(rawNum)
        val otherCalls = CallSessionBus.allCalls.any {
            it != call && CallSessionBus.getStateOf(it) != Call.STATE_DISCONNECTED
        }
        if (!otherCalls) {
            CallerVoiceAnnouncer.announceIncoming(
                context = this,
                assessment = assessment,
                enabled = prefs.announceCallerVoice,
                headsetOnly = prefs.announceHeadsetOnly
            )
        }

        // Đang dùng máy (đã mở khóa) thì hiện thẻ nhỏ phía trên, không chiếm cả màn hình.
        val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager
        val km = getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
        val unlocked = pm?.isInteractive == true && km?.isKeyguardLocked == false
        if (!otherCalls && !CallSessionBus.isInCallUiVisible && unlocked &&
            prefs.headsUpIncomingBannerEnabled && Settings.canDrawOverlays(this)
        ) {
            val preCtx = try {
                repo.buildPreCallContextSummary(rawNum)
            } catch (_: Throwable) {
                null
            }
            if (!headsUpBanner.show(assessment, preCtx)) launchFullInCallUi()
        } else {
            launchFullInCallUi()
        }
    }

    override fun onCallRemoved(call: Call) {
        super.onCallRemoved(call)
        if (infos[call]?.ended == false) handleCallEnded(call)
        call.unregisterCallback(callCallback)
        infos.remove(call)
        CallSessionBus.forget(call)
        publishState()
        if (CallSessionBus.activeCall == null) {
            CallerVoiceAnnouncer.stop()
            hideFloatingCapsule()
            hideHeadsUpBanner()
            CallRecorder.releaseIfIdle(this)
        }
    }

    private fun onCallConnected(call: Call) {
        CallerVoiceAnnouncer.stop()
        hideHeadsUpBanner()
        if (!CallSessionBus.markConnected(call)) return
        triggerCallConnectHaptic()
    }

    /** Cuộc gọi đang nói chuyện mà trình ghi âm được phép ghi; null nếu chưa ai nhấc máy. */
    fun recordingTarget(): CallRecorder.Target? {
        val call = CallSessionBus.activeCall ?: return null
        if (CallSessionBus.getStateOf(call) != Call.STATE_ACTIVE) return null
        val info = infos[call]
        return CallRecorder.Target(call, info?.rawNumber.orEmpty(), info?.isIncoming == true)
    }

    private fun handleCallEnded(call: Call) {
        val info = infos[call] ?: return
        if (info.ended) return
        info.ended = true

        val connectedAt = CallSessionBus.connectedAtOf(call)
        val wasConnected = connectedAt > 0L
        val duration = if (wasConnected) (System.currentTimeMillis() - connectedAt).coerceAtLeast(0L) else 0L
        val cause = call.details?.disconnectCause?.code
        val rawNum = info.rawNumber
        val prefs = DialerPrefs(this)

        CallSessionBus.lastEndSummary = endSummary(info.isIncoming, wasConnected, duration, cause)
        CallRecorder.stopFor(call)
        if (wasConnected) triggerCallDisconnectHaptic()

        if (info.isIncoming && !wasConnected && rawNum.isNotEmpty() && cause == DisconnectCause.MISSED) {
            MissedCallNotifier.notifyMissedCall(this, rawNum)
        }

        val stillLive = CallSessionBus.allCalls.any {
            it != call && CallSessionBus.getStateOf(it) != Call.STATE_DISCONNECTED
        }

        // Tự gọi lại chỉ khi máy kia bận và không còn cuộc gọi nào khác.
        val dialAgeMs = System.currentTimeMillis() - info.addedAtMs
        if (!stillLive && !info.isIncoming && !wasConnected && rawNum.isNotEmpty() && dialAgeMs >= 800L &&
            prefs.autoRedialEnabled && cause == DisconnectCause.BUSY
        ) {
            CallSessionBus.pendingAutoRedialNumber = rawNum
            try {
                startActivity(Intent(this, MainDialerActivity::class.java).apply {
                    action = MainDialerActivity.ACTION_AUTO_REDIAL_PROMPT
                    putExtra(MainDialerActivity.EXTRA_AUTO_REDIAL_NUMBER, rawNum)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                })
            } catch (_: Throwable) {
            }
        }

        publishState()
        if (!stillLive) {
            CallerVoiceAnnouncer.stop()
            hideHeadsUpBanner()
            hideFloatingCapsule()
            if (info.isIncoming && cause != DisconnectCause.MISSED) maybeShowPostCallQuickTag(rawNum)
        }
        CallSessionBus.notifyEnded(rawNum, duration, info.isIncoming)
    }

    private fun endSummary(incoming: Boolean, connected: Boolean, durationMs: Long, cause: Int?): String = when {
        connected -> "Đã kết thúc · ${formatCallDuration(durationMs)}"
        cause == DisconnectCause.BUSY -> "Máy bận"
        cause == DisconnectCause.MISSED -> "Cuộc gọi nhỡ"
        cause == DisconnectCause.REJECTED -> if (incoming) "Đã từ chối" else "Máy kia từ chối"
        cause == DisconnectCause.ERROR -> "Không gọi được"
        cause == DisconnectCause.RESTRICTED -> "SIM chưa cho phép gọi số này"
        else -> "Đã kết thúc"
    }

    private val coalescedPublish = Runnable { publishState() }

    /** Chi tiết cuộc gọi đổi rất dồn dập lúc kết nối; gom lại thành một lần cập nhật. */
    private fun publishSoon() {
        mainHandler.removeCallbacks(coalescedPublish)
        mainHandler.postDelayed(coalescedPublish, COALESCE_MS)
    }

    /** Chọn lại cuộc gọi chính rồi báo đúng trạng thái của chính cuộc đó cho giao diện. */
    private fun publishState() {
        val primary = CallSessionBus.recomputePrimary()
        CallRecorder.onCallStatesChanged(this)
        updateProximity()
        CallSessionBus.notifyUpdated(primary, CallSessionBus.getStateOf(primary))
        refreshNotifications()
    }

    // ---- âm thanh và cảm biến tiệm cận ------------------------------------------------------

    @Deprecated("Deprecated in Java")
    override fun onCallAudioStateChanged(audioState: CallAudioState?) {
        @Suppress("DEPRECATION")
        super.onCallAudioStateChanged(audioState)
        updateProximity()
        CallSessionBus.notifyAudioStateChanged()
    }

    /** Chỉ tắt màn hình khi áp tai lúc đang nghe bằng loa trong. */
    private fun updateProximity() {
        val need = CallSessionBus.hasLiveCall() && CallSessionBus.audioRoute == CallAudioState.ROUTE_EARPIECE
        if (!need) {
            releaseProximity()
            return
        }
        if (proximityLock?.isHeld == true) return
        try {
            val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return
            if (!pm.isWakeLockLevelSupported(PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK)) return
            proximityLock = pm.newWakeLock(
                PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK,
                "ColorOS17Dialer:Proximity"
            ).apply {
                setReferenceCounted(false)
                acquire(PROXIMITY_TIMEOUT_MS)
            }
        } catch (_: Throwable) {
        }
    }

    private fun releaseProximity() {
        val lock = proximityLock ?: return
        proximityLock = null
        try {
            if (lock.isHeld) lock.release(PowerManager.RELEASE_FLAG_WAIT_FOR_NO_PROXIMITY)
        } catch (_: Throwable) {
        }
    }

    // ---- thông báo --------------------------------------------------------------------------

    private fun notificationManager(): NotificationManager? =
        getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager

    /**
     * Cập nhật hai thông báo: cuộc gọi đến (khi màn hình gọi chưa hiện được) và cuộc gọi đang diễn ra
     * (khi người dùng đã rời màn hình gọi). Chạm để quay lại cuộc gọi.
     */
    fun refreshNotifications() {
        mainHandler.post {
            val nm = notificationManager() ?: return@post
            try {
                refreshRingingNotification(nm)
                refreshOngoingNotification(nm)
            } catch (_: Throwable) {
            }
        }
    }

    private fun refreshRingingNotification(nm: NotificationManager) {
        val ringing = CallSessionBus.allCalls.firstOrNull { CallSessionBus.getStateOf(it) == Call.STATE_RINGING }
        val info = ringing?.let { infos[it] }
        val locked = (getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager)?.isKeyguardLocked == true
        val uiShown = CallSessionBus.isInCallUiVisible || (headsUpBanner.isShowing && !locked)
        if (ringing == null || info == null || uiShown ||
            System.currentTimeMillis() - info.addedAtMs < RINGING_FALLBACK_DELAY_MS - 50L
        ) {
            nm.cancel(RINGING_NOTIFICATION_ID)
            return
        }
        if (nm.getNotificationChannel(RINGING_CHANNEL_ID) == null) {
            nm.createNotificationChannel(
                NotificationChannel(RINGING_CHANNEL_ID, "Cuộc gọi đến", NotificationManager.IMPORTANCE_HIGH).apply {
                    description = "Hiện khi hệ thống không mở được màn hình cuộc gọi"
                    setSound(null, null)
                    enableVibration(false)
                    lockscreenVisibility = Notification.VISIBILITY_PUBLIC
                }
            )
        }
        val answerPi = PendingIntent.getActivity(
            this, 2,
            callScreenIntent().putExtra(InCallActivity.EXTRA_ANSWER_NOW, true),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val openPi = openCallScreenPendingIntent()
        val notification = NotificationCompat.Builder(this, RINGING_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_phone_filled)
            .setContentTitle("Cuộc gọi đến")
            .setContentText(if (locked && DialerPrefs(this).lockScreenPrivacyMask) "Đã ẩn thông tin" else labelFor(ringing))
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openPi)
            .setFullScreenIntent(openPi, true)
            .addAction(R.drawable.ic_phone_filled, "Nghe", answerPi)
            .addAction(R.drawable.ic_phone_end, "Từ chối", actionPendingIntent(3, CallActionReceiver.ACTION_DECLINE))
            .build()
        nm.notify(RINGING_NOTIFICATION_ID, notification)
    }

    private fun refreshOngoingNotification(nm: NotificationManager) {
        val live = CallSessionBus.allCalls.filter {
            val st = CallSessionBus.getStateOf(it)
            st != Call.STATE_DISCONNECTED && st != Call.STATE_RINGING
        }
        if (live.isEmpty() || CallSessionBus.isInCallUiVisible) {
            nm.cancel(ONGOING_NOTIFICATION_ID)
            return
        }
        ensureOngoingChannel(nm)
        val primary = CallSessionBus.activeCall?.takeIf { it in live } ?: live.first()
        val connectedAt = CallSessionBus.connectedAtOf(primary)
        val recording = CallRecorder.isRecording
        val text = when {
            recording -> "Đang ghi âm · Chạm để quay lại cuộc gọi"
            connectedAt > 0L -> "Chạm để quay lại cuộc gọi"
            else -> "Đang kết nối… Chạm để quay lại"
        }
        val builder = NotificationCompat.Builder(this, ONGOING_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_phone_filled)
            .setContentTitle("Đang gọi · ${labelFor(primary)}")
            .setContentText(text)
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openCallScreenPendingIntent())
            .addAction(R.drawable.ic_phone_end, "Kết thúc", actionPendingIntent(1, CallActionReceiver.ACTION_HANGUP))
        if (recording) {
            builder.addAction(
                R.drawable.ic_call_mic_off, "Dừng ghi âm",
                actionPendingIntent(4, CallActionReceiver.ACTION_STOP_RECORDING)
            )
        }
        if (connectedAt > 0L) {
            builder.setShowWhen(true).setWhen(connectedAt).setUsesChronometer(true)
        }
        nm.notify(ONGOING_NOTIFICATION_ID, builder.build())
    }

    private fun ensureOngoingChannel(nm: NotificationManager) {
        if (nm.getNotificationChannel(ONGOING_CHANNEL_ID) != null) return
        nm.createNotificationChannel(
            NotificationChannel(ONGOING_CHANNEL_ID, "Cuộc gọi đang diễn ra", NotificationManager.IMPORTANCE_LOW).apply {
                setShowBadge(false)
            }
        )
    }

    private fun labelFor(call: Call): String {
        if (CallSessionBus.isConference(call)) return "Cuộc gọi nhóm (${call.children.size})"
        val info = infos[call] ?: return "Cuộc gọi"
        if (info.rawNumber.isEmpty()) return "Số ẩn"
        info.label?.let { return it }
        return try {
            TelecomRepository(this).evaluateNumber(info.rawNumber).titleText.also { info.label = it }
        } catch (_: Throwable) {
            info.rawNumber
        }
    }

    private fun callScreenIntent(): Intent = Intent(this, InCallActivity::class.java)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)

    private fun openCallScreenPendingIntent(): PendingIntent = PendingIntent.getActivity(
        this, 0, callScreenIntent(),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    private fun actionPendingIntent(requestCode: Int, action: String): PendingIntent = PendingIntent.getBroadcast(
        this, requestCode,
        Intent(this, CallActionReceiver::class.java).setAction(action),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    // ---- dịch vụ nền trước để được dùng micro khi ghi âm ------------------------------------

    /**
     * Android chỉ cho ứng dụng dùng micro khi rời màn hình nếu có dịch vụ nền trước loại "microphone".
     * Trả về false nếu hệ thống từ chối; khi đó vẫn ghi được trong lúc màn hình gọi đang mở.
     */
    fun enterRecordingForeground(): Boolean = try {
        val nm = notificationManager()
        if (nm != null) ensureOngoingChannel(nm)
        val notification = NotificationCompat.Builder(this, ONGOING_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_record_dot)
            .setContentTitle("Đang ghi âm cuộc gọi")
            .setContentText("Chạm để quay lại cuộc gọi")
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openCallScreenPendingIntent())
            .addAction(
                R.drawable.ic_call_mic_off, "Dừng ghi âm",
                actionPendingIntent(4, CallActionReceiver.ACTION_STOP_RECORDING)
            )
            .build()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            startForeground(RECORDING_NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
        } else {
            startForeground(RECORDING_NOTIFICATION_ID, notification)
        }
        true
    } catch (_: Throwable) {
        false
    }

    fun leaveRecordingForeground() {
        try {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } catch (_: Throwable) {
        }
    }

    // ---- viên thuốc nổi và thẻ cuộc gọi đến -------------------------------------------------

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

    private fun launchFullInCallUi() {
        try {
            startActivity(callScreenIntent())
        } catch (_: Throwable) {
        }
    }

    // ---- rung và gắn nhãn sau cuộc gọi ------------------------------------------------------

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
        const val RINGING_CHANNEL_ID = "ringing_call"
        const val RINGING_NOTIFICATION_ID = 7102
        const val RECORDING_NOTIFICATION_ID = 7103
        const val RINGING_FALLBACK_DELAY_MS = 1_200L
        const val RINGING_RECHECK_MS = 1_500L
        const val COALESCE_MS = 60L
        const val PROXIMITY_TIMEOUT_MS = 4 * 60 * 60 * 1000L
    }
}
