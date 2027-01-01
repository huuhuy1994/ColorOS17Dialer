package com.example.coloros17dialer.service

import android.os.Build
import android.os.Handler
import android.os.Looper
import android.telecom.Call
import android.telecom.CallAudioState
import android.telecom.VideoProfile
import com.example.coloros17dialer.core.model.CallerAssessment
import com.example.coloros17dialer.core.spam.VietnamesePhoneClassifier
import com.example.coloros17dialer.core.voice.CallerVoiceAnnouncer
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Trạng thái cuộc gọi dùng chung giữa dịch vụ cuộc gọi, màn hình gọi, màn hình chính và viên thuốc nổi.
 * Mọi thay đổi đều đến từ Telecom trên luồng chính.
 */
object CallSessionBus {

    interface Listener {
        fun onCallUpdated(call: Call?, state: Int)
        fun onCallEnded(rawNumber: String, durationMs: Long, wasIncoming: Boolean)

        /** Đường âm thanh hoặc trạng thái mic đã đổi (kể cả do tai nghe hay hệ thống). */
        fun onAudioStateChanged() {}

        /** Nhà mạng chờ người dùng xác nhận trước khi gửi tiếp các số sau dấu ";". */
        fun onPostDialWait(call: Call, remaining: String) {}
    }

    var inCallService: LiquidInCallService? = null
    val allCalls = CopyOnWriteArrayList<Call>()
    var activeCall: Call? = null

    /** Kết quả lọc số gần nhất, dùng lại để màn hình gọi không phải tra lần nữa. */
    @Volatile
    private var lastScreened: Pair<CallerAssessment, Long>? = null

    var pendingAutoRedialNumber: String? = null

    /** Câu ngắn về cuộc gọi vừa kết thúc, ví dụ "Máy bận" hoặc "Đã kết thúc · 02:13". */
    @Volatile
    var lastEndSummary: String? = null

    /** Lần gần nhất có người nhấc máy (dùng để dừng vòng tự gọi lại). */
    @Volatile
    var lastConnectedAtMs: Long = 0L
        private set

    @Volatile
    var lastCapsuleLabel: String = "Đang gọi"

    /** Màn hình chính đang ở trước: lúc này đã có thanh "Đang gọi", không hiện viên thuốc nổi. */
    @Volatile
    var isMainUiVisible: Boolean = false

    private val connectedAt = ConcurrentHashMap<Call, Long>()
    private val listeners = CopyOnWriteArrayList<Listener>()
    private val mainHandler = Handler(Looper.getMainLooper())
    private var inCallUiOwner: Any? = null

    /** Màn hình cuộc gọi có đang hiển thị hay không. */
    val isInCallUiVisible: Boolean get() = inCallUiOwner != null

    /** Thời điểm cuộc gọi chính được kết nối (0 nếu chưa kết nối). */
    val callConnectedAtMs: Long get() = connectedAtOf(activeCall)

    fun addListener(l: Listener) {
        listeners.addIfAbsent(l)
    }

    fun removeListener(l: Listener) {
        listeners.remove(l)
    }

    fun getStateOf(c: Call?): Int {
        if (c == null) return Call.STATE_DISCONNECTED
        @Suppress("DEPRECATION")
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            c.details?.state ?: Call.STATE_DISCONNECTED
        } else {
            c.state
        }
    }

    fun rememberScreened(assessment: CallerAssessment) {
        lastScreened = assessment to System.currentTimeMillis()
    }

    fun screenedAssessmentFor(rawNumber: String?): CallerAssessment? {
        val (assessment, at) = lastScreened ?: return null
        if (assessment.normalizedNumber.isEmpty()) return null
        if (System.currentTimeMillis() - at > SCREENED_TTL_MS) return null
        return assessment.takeIf { it.normalizedNumber == VietnamesePhoneClassifier.normalizeNumber(rawNumber) }
    }

    /** Bỏ kết quả lọc đã nhớ khi người dùng vừa đổi nhãn, chặn hoặc tin cậy một số. */
    fun clearScreened() {
        lastScreened = null
    }

    // ---- thời lượng riêng cho từng cuộc gọi -------------------------------------------------

    fun connectedAtOf(c: Call?): Long = if (c == null) 0L else connectedAt[c] ?: 0L

    /** Ghi nhận lần đầu cuộc gọi được kết nối. Trả về true nếu đây là lần đầu. */
    fun markConnected(c: Call): Boolean {
        if (connectedAt.containsKey(c)) return false
        val fromTelecom = c.details?.connectTimeMillis ?: 0L
        val now = System.currentTimeMillis()
        connectedAt[c] = if (fromTelecom in 1L..now) fromTelecom else now
        lastConnectedAtMs = now
        return true
    }

    fun forget(c: Call) {
        allCalls.remove(c)
        connectedAt.remove(c)
        if (activeCall == c) activeCall = null
    }

    // ---- chọn cuộc gọi chính ----------------------------------------------------------------

    private fun rank(c: Call): Int = when (getStateOf(c)) {
        Call.STATE_ACTIVE -> 0
        Call.STATE_DIALING, Call.STATE_CONNECTING, Call.STATE_SELECT_PHONE_ACCOUNT,
        Call.STATE_PULLING_CALL -> 1
        Call.STATE_RINGING -> 2
        Call.STATE_HOLDING -> 3
        else -> 4
    }

    /** Các cuộc gọi còn sống, không tính từng nhánh nằm trong cuộc gọi nhóm. */
    private fun topLevelCalls(): List<Call> {
        val live = allCalls.filter { getStateOf(it) != Call.STATE_DISCONNECTED }
        val top = live.filter { it.parent == null }
        return top.ifEmpty { live }
    }

    /**
     * Chọn cuộc gọi chính theo thứ tự: đang nói, đang gọi đi, đang đổ chuông, đang giữ máy.
     * Cuộc đang hiển thị được giữ nguyên nếu không có cuộc nào ưu tiên cao hơn.
     */
    fun recomputePrimary(): Call? {
        val top = topLevelCalls()
        val best = top.minByOrNull { rank(it) }
        val current = activeCall
        activeCall = if (current != null && best != null && current in top && rank(current) <= rank(best)) {
            current
        } else {
            best
        }
        return activeCall
    }

    fun getSecondaryCall(): Call? {
        val primary = activeCall
        return topLevelCalls().firstOrNull {
            it != primary && getStateOf(it) != Call.STATE_DISCONNECTING
        }
    }

    fun isConference(c: Call?): Boolean =
        c?.details?.hasProperty(Call.Details.PROPERTY_CONFERENCE) == true

    fun canMergeConference(): Boolean {
        val primary = activeCall ?: return false
        val secondary = getSecondaryCall() ?: return false
        if (getStateOf(secondary) == Call.STATE_RINGING) return false
        if (primary.details?.can(Call.Details.CAPABILITY_MERGE_CONFERENCE) == true) return true
        return primary.conferenceableCalls.contains(secondary) || secondary.conferenceableCalls.contains(primary)
    }

    /** Có cuộc gọi đã nhấc máy hoặc đang gọi đi (không tính cuộc đang đổ chuông). */
    fun hasLiveCall(): Boolean = allCalls.any {
        val s = getStateOf(it)
        s != Call.STATE_DISCONNECTED && s != Call.STATE_DISCONNECTING && s != Call.STATE_RINGING
    }

    // ---- thông báo tới giao diện ------------------------------------------------------------

    fun notifyUpdated(call: Call?, state: Int) {
        for (l in listeners) l.onCallUpdated(call, state)
    }

    fun notifyEnded(rawNumber: String, durationMs: Long, wasIncoming: Boolean) {
        for (l in listeners) l.onCallEnded(rawNumber, durationMs, wasIncoming)
    }

    fun notifyAudioStateChanged() {
        for (l in listeners) l.onAudioStateChanged()
    }

    fun notifyPostDialWait(call: Call, remaining: String) {
        for (l in listeners) l.onPostDialWait(call, remaining)
    }

    /**
     * Màn hình gọi báo mình hiện hay ẩn. Phải kèm [owner] vì khi mở lại, màn hình mới có thể hiện
     * trước khi màn hình cũ kịp báo ẩn.
     */
    fun updateInCallUiVisible(owner: Any, visible: Boolean) {
        val before = isInCallUiVisible
        if (visible) {
            inCallUiOwner = owner
        } else if (inCallUiOwner === owner) {
            inCallUiOwner = null
        }
        if (before != isInCallUiVisible) inCallService?.refreshNotifications()
    }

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

    // ---- điều khiển cuộc gọi ----------------------------------------------------------------

    fun answerCall(target: Call? = activeCall) {
        CallerVoiceAnnouncer.stop()
        hideHeadsUpBanner()
        val c = target ?: return
        if (getStateOf(c) == Call.STATE_RINGING) c.answer(VideoProfile.STATE_AUDIO_ONLY)
    }

    fun declineOrDisconnect(target: Call? = activeCall) {
        CallerVoiceAnnouncer.stop()
        hideHeadsUpBanner()
        val c = target ?: return
        if (getStateOf(c) == Call.STATE_RINGING) {
            c.reject(false, null)
        } else {
            c.disconnect()
        }
    }

    /**
     * Từ chối kèm tin nhắn. Hệ thống tự gửi SMS bằng đúng SIM nhận cuộc gọi,
     * nên app không gửi thêm lần nữa (trước đây người gọi nhận hai tin giống nhau).
     */
    fun rejectWithSmsMessage(message: String) {
        CallerVoiceAnnouncer.stop()
        hideHeadsUpBanner()
        val c = activeCall ?: return
        if (getStateOf(c) == Call.STATE_RINGING) {
            c.reject(true, message)
        } else {
            c.disconnect()
        }
    }

    fun swapCalls() {
        val primary = activeCall ?: return
        val secondary = getSecondaryCall() ?: return
        try {
            when (getStateOf(secondary)) {
                // Telecom tự giữ máy cuộc đang nói khi nhận cuộc thứ hai.
                Call.STATE_RINGING -> secondary.answer(VideoProfile.STATE_AUDIO_ONLY)
                Call.STATE_HOLDING -> secondary.unhold()
                else -> primary.hold()
            }
        } catch (_: Throwable) {
        }
    }

    fun mergeConference(): Boolean {
        val primary = activeCall ?: return false
        val secondary = getSecondaryCall() ?: return false
        return try {
            // Đã là cuộc gọi nhóm thì nhập thêm người; ngược lại ghép hai cuộc thành nhóm.
            if (primary.conferenceableCalls.isEmpty() &&
                primary.details?.can(Call.Details.CAPABILITY_MERGE_CONFERENCE) == true
            ) {
                primary.mergeConference()
            } else {
                primary.conference(secondary)
            }
            true
        } catch (_: Throwable) {
            false
        }
    }

    /** Trả về false nếu nhà mạng không cho giữ máy lúc này. */
    fun toggleHold(hold: Boolean): Boolean {
        val c = activeCall ?: return false
        if (hold && c.details?.can(Call.Details.CAPABILITY_HOLD) != true) return false
        if (hold) c.hold() else c.unhold()
        return true
    }

    private val toneQueue = ArrayDeque<Char>()
    private var tonePlaying = false

    /**
     * Gửi âm phím tổng đài. Giữ âm một nhịp ngắn vì nhiều tổng đài bỏ qua âm quá ngắn, và xếp hàng các phím
     * bấm dồn: gửi chồng lên nhau thì tổng đài nghe thiếu số.
     */
    fun playDtmf(digit: Char) {
        mainHandler.post {
            toneQueue.addLast(digit)
            if (!tonePlaying) nextTone()
        }
    }

    private fun nextTone() {
        val c = activeCall
        val digit = toneQueue.removeFirstOrNull()
        if (c == null || digit == null) {
            toneQueue.clear()
            tonePlaying = false
            return
        }
        tonePlaying = true
        try { c.playDtmfTone(digit) } catch (_: Throwable) { }
        mainHandler.postDelayed({
            try { c.stopDtmfTone() } catch (_: Throwable) { }
            mainHandler.postDelayed({ nextTone() }, DTMF_GAP_MS)
        }, DTMF_TONE_MS)
    }

    // ---- âm thanh: luôn lấy trạng thái thật từ Telecom --------------------------------------

    private val audioState: CallAudioState?
        @Suppress("DEPRECATION")
        get() = try {
            inCallService?.callAudioState
        } catch (_: Throwable) {
            null
        }

    val isMuted: Boolean get() = audioState?.isMuted == true

    val isSpeakerOn: Boolean get() = audioState?.route == CallAudioState.ROUTE_SPEAKER

    val audioRoute: Int get() = audioState?.route ?: CallAudioState.ROUTE_EARPIECE

    val isBluetoothAvailable: Boolean
        get() = ((audioState?.supportedRouteMask ?: 0) and CallAudioState.ROUTE_BLUETOOTH) != 0

    /** Có tai nghe dây hoặc Bluetooth: khi đó không tự bật loa ngoài. */
    val isHeadsetAvailable: Boolean
        get() = ((audioState?.supportedRouteMask ?: 0) and
            (CallAudioState.ROUTE_BLUETOOTH or CallAudioState.ROUTE_WIRED_HEADSET)) != 0

    fun setMuted(mute: Boolean) {
        inCallService?.setMuted(mute)
    }

    fun setAudioRoute(route: Int) {
        try {
            @Suppress("DEPRECATION")
            inCallService?.setAudioRoute(route)
        } catch (_: Throwable) {
        }
    }

    fun setSpeakerphone(enabled: Boolean) {
        val route = when {
            enabled -> CallAudioState.ROUTE_SPEAKER
            isBluetoothAvailable -> CallAudioState.ROUTE_BLUETOOTH
            else -> CallAudioState.ROUTE_WIRED_OR_EARPIECE
        }
        setAudioRoute(route)
    }

    private const val DTMF_TONE_MS = 140L
    /** Khoảng lặng giữa hai âm để tổng đài tách được hai phím giống nhau. */
    private const val DTMF_GAP_MS = 60L
    private const val SCREENED_TTL_MS = 2 * 60 * 1000L
}
