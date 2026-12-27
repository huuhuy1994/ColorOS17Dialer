package com.example.coloros17dialer.core.record

import android.Manifest
import android.accessibilityservice.AccessibilityServiceInfo
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.os.Handler
import android.os.Looper
import android.telecom.Call
import android.telecom.CallAudioState
import android.view.accessibility.AccessibilityManager
import android.widget.Toast
import androidx.core.content.ContextCompat
import com.example.coloros17dialer.core.data.TelecomRepository
import com.example.coloros17dialer.core.storage.DialerPrefs
import com.example.coloros17dialer.core.util.formatCallDuration
import com.example.coloros17dialer.service.CallSessionBus
import com.example.coloros17dialer.service.LiquidInCallService
import java.io.File
import java.util.Collections
import java.util.WeakHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Chế độ tự ghi âm. */
enum class AutoRecordMode(val id: String, val title: String) {
    OFF("off", "Tắt, tự bấm khi cần"),
    UNKNOWN("unknown", "Chỉ số ngoài danh bạ"),
    ALL("all", "Mọi cuộc gọi");

    companion object {
        fun fromId(id: String?): AutoRecordMode = entries.firstOrNull { it.id == id } ?: OFF
    }
}

/**
 * Điều khiển việc ghi âm cuộc gọi. Có hai cách thu:
 * - Hai chiều: nhờ Shizuku thu thẳng tiếng cuộc gọi, rõ cả hai bên.
 * - Bằng mic: cần bật dịch vụ trợ năng của app; tiếng người bên kia chỉ rõ khi mở loa ngoài.
 *
 * Trạng thái chỉ thay đổi trên luồng chính; việc thu và nén chạy ở luồng riêng.
 */
@SuppressLint("StaticFieldLeak") // Chỉ giữ applicationContext.
object CallRecorder {

    enum class Readiness { TWO_WAY, MIC, NEEDS_SETUP }

    /** Thông tin cuộc gọi cần ghi. */
    class Target(val call: Call, val rawNumber: String, val incoming: Boolean)

    private class Session(val context: Context, val target: Target, val automatic: Boolean) {
        val startedAtMs: Long = System.currentTimeMillis()

        @Volatile
        var stop = false

        @Volatile
        var paused = false
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private var session: Session? = null

    /** Cuộc gọi không tự ghi nữa: người dùng đã bấm dừng, hoặc vừa ghi lỗi. */
    private val skipAuto: MutableSet<Call> = Collections.newSetFromMap(WeakHashMap())
    private val autoDecision = WeakHashMap<Call, Boolean>()

    /** Đang ghi hoặc đang chuẩn bị ghi. */
    @Volatile
    var isRecording: Boolean = false
        private set

    /** Thời điểm bắt đầu có tiếng; 0 khi còn đang chuẩn bị. */
    @Volatile
    var recordingSinceMs: Long = 0L
        private set

    @Volatile
    var isTwoWay: Boolean = false
        private set

    // ---- kiểm tra điều kiện -----------------------------------------------------------------

    fun hasMicPermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED

    fun isAccessibilityEnabled(context: Context): Boolean = try {
        val am = context.getSystemService(Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager
        am?.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
            ?.any { it.resolveInfo?.serviceInfo?.packageName == context.packageName } == true
    } catch (_: Throwable) {
        false
    }

    fun isMicReady(context: Context): Boolean = hasMicPermission(context) && isAccessibilityEnabled(context)

    fun readiness(context: Context): Readiness = when {
        ShizukuBridge.state(context) == ShizukuBridge.State.READY -> Readiness.TWO_WAY
        isMicReady(context) -> Readiness.MIC
        else -> Readiness.NEEDS_SETUP
    }

    // ---- bắt đầu và dừng (luồng chính) ------------------------------------------------------

    /** Người dùng bấm "Ghi âm". Trả về false nếu chưa có cuộc gọi đang nói. */
    fun startManually(service: LiquidInCallService): Boolean {
        if (isRecording) return true
        val target = service.recordingTarget() ?: return false
        skipAuto.remove(target.call)
        begin(service, target, automatic = false)
        return true
    }

    /** Người dùng bấm dừng: lưu bản ghi và không tự ghi lại cuộc này. */
    fun stop() {
        val s = session ?: return
        skipAuto.add(s.target.call)
        s.stop = true
    }

    fun stopFor(call: Call) {
        val s = session ?: return
        if (s.target.call == call) s.stop = true
    }

    /** Dịch vụ gọi mỗi khi trạng thái cuộc gọi đổi: tự ghi, tạm nghỉ khi giữ máy, đổi sang cuộc khác. */
    fun onCallStatesChanged(service: LiquidInCallService) {
        val s = session
        if (s == null) {
            autoStartIfWanted(service)
            return
        }
        val held = CallSessionBus.getStateOf(s.target.call) == Call.STATE_HOLDING
        s.paused = held
        // Ghi tự động: mỗi cuộc một tệp, nên chuyển sang cuộc khác thì đóng tệp cũ.
        if (held && s.automatic) {
            val other = CallSessionBus.activeCall
            if (other != null && other != s.target.call && CallSessionBus.getStateOf(other) == Call.STATE_ACTIVE) {
                s.stop = true
            }
        }
    }

    /** Có cuộc gọi mới: nạp sẵn tiến trình thu hai chiều nếu người dùng đã dùng ghi âm. */
    fun onCallAdded(context: Context) {
        try {
            if (DialerPrefs(context).recordConsentShown) ShizukuBridge.prewarm(context.applicationContext)
        } catch (_: Throwable) {
        }
    }

    /** Hết cuộc gọi: tắt tiến trình thu để không tốn bộ nhớ. */
    fun releaseIfIdle(context: Context) {
        val app = context.applicationContext
        mainHandler.postDelayed({
            if (session == null && CallSessionBus.allCalls.isEmpty()) ShizukuBridge.shutdown(app)
        }, RELEASE_DELAY_MS)
    }

    private fun autoStartIfWanted(service: LiquidInCallService) {
        val target = service.recordingTarget() ?: return
        if (target.call in skipAuto) return
        val prefs = DialerPrefs(service)
        if (!prefs.recordConsentShown) return
        val wanted = when (prefs.autoRecordMode) {
            AutoRecordMode.OFF -> return
            AutoRecordMode.ALL -> true
            AutoRecordMode.UNKNOWN -> autoDecision.getOrPut(target.call) {
                TelecomRepository(service).findContactNameByNumber(target.rawNumber) == null
            }
        }
        if (wanted) begin(service, target, automatic = true)
    }

    private fun begin(service: LiquidInCallService, target: Target, automatic: Boolean) {
        val s = Session(service.applicationContext, target, automatic)
        session = s
        isRecording = true
        recordingSinceMs = 0L
        isTwoWay = false
        CallSessionBus.notifyRecordingChanged()
        Thread({ run(s) }, "call-recorder").start()
    }

    private fun finishOnMain(s: Session, message: String?, failed: Boolean) {
        mainHandler.post {
            if (session === s) {
                session = null
                isRecording = false
                recordingSinceMs = 0L
            }
            if (failed) skipAuto.add(s.target.call)
            CallSessionBus.inCallService?.leaveRecordingForeground()
            if (message != null) Toast.makeText(s.context, message, Toast.LENGTH_LONG).show()
            CallSessionBus.notifyRecordingChanged()
            // Còn cuộc gọi khác đang nói (vừa chuyển cuộc) thì ghi tiếp cuộc đó nếu đã bật tự ghi.
            CallSessionBus.inCallService?.let { if (session == null) autoStartIfWanted(it) }
        }
    }

    // ---- luồng ghi âm -----------------------------------------------------------------------

    private fun run(s: Session) {
        var source: PcmSource? = null
        var writer: AacFileWriter? = null
        val part = RecordingStore.newPartFile(s.context, s.startedAtMs)
        val watch = SilenceWatch()
        var twoWay = false
        var failure: String? = null
        var heard = false
        try {
            val first = openTwoWay(s.context) ?: openMic(s)
            if (first == null) {
                failure = notReadyMessage(s.context)
                return
            }
            source = first
            twoWay = first.twoWay
            val w = AacFileWriter(part)
            writer = w
            markRecording(s, twoWay)

            var leveler = VoiceLeveler(if (twoWay) 3f else 8f)
            val buf = ShortArray(FRAME_SAMPLES)
            var idleReads = 0
            while (!s.stop) {
                val current = source ?: break
                val n = current.read(buf)
                val stalled = n == 0 && ++idleReads >= MAX_IDLE_READS
                if (n > 0) idleReads = 0
                if (n < 0 || stalled || deadOnArrival(current, watch)) {
                    // Nguồn hai chiều hỏng thì chuyển sang mic và ghi tiếp vào cùng tệp.
                    current.close()
                    source = null
                    heard = heard || watch.heardAnything
                    // Cuộc gọi vừa kết thúc cũng làm nguồn ngắt; chờ một nhịp để phân biệt với lỗi thật.
                    if (heard && !s.stop) Thread.sleep(CALL_END_GRACE_MS)
                    if (s.stop) break
                    val next = if (current.twoWay) openMic(s) else null
                    if (next == null) {
                        failure = if (heard) MSG_INTERRUPTED else MSG_SILENCED
                        break
                    }
                    source = next
                    if (!heard) twoWay = false
                    watch.reset()
                    idleReads = 0
                    leveler = VoiceLeveler(8f)
                    markRecording(s, twoWay = false)
                    continue
                }
                if (n == 0 || s.paused) continue
                watch.add(buf, n)
                leveler.process(buf, n)
                w.write(buf, n)
            }
        } catch (_: Throwable) {
            failure = MSG_INTERRUPTED
        } finally {
            source?.close()
            finalizeFile(s, part, writer, twoWay, heard || watch.heardAnything, failure)
        }
    }

    /** 5 giây đầu toàn số 0 (mà không phải do tắt mic) nghĩa là hệ thống đang chặn thu. */
    private fun deadOnArrival(source: PcmSource, watch: SilenceWatch): Boolean {
        if (watch.heardAnything) return false
        if (watch.elapsedMs < DEAD_AFTER_MS) return false
        return source.isSilencedBySystem() || !CallSessionBus.isMuted
    }

    private fun finalizeFile(
        s: Session,
        part: File,
        writer: AacFileWriter?,
        twoWay: Boolean,
        heard: Boolean,
        failure: String?
    ) {
        val duration = writer?.durationMs ?: 0L
        val closed = writer?.finish() == true
        val saved = if (heard && closed && duration >= MIN_KEEP_MS) {
            RecordingStore.commit(
                part, s.startedAtMs, s.target.incoming, twoWay, duration, s.target.rawNumber
            )
        } else {
            null
        }
        if (saved == null) part.delete()
        RecordingStore.cleanUp(s.context, DialerPrefs(s.context).recordKeepDays)
        val message = when {
            saved != null && failure != null -> "$failure Đã lưu phần ghi được (${formatCallDuration(duration)})."
            saved != null -> "Đã lưu bản ghi âm ${formatCallDuration(duration)}"
            failure != null -> failure
            duration < MIN_KEEP_MS -> null
            !heard -> MSG_SILENCED
            else -> "Không lưu được bản ghi âm. Kiểm tra dung lượng trống của máy."
        }
        finishOnMain(s, message, failed = failure != null)
    }

    private fun openTwoWay(context: Context): PcmSource? {
        if (!ShizukuBridge.isInstalled(context)) return null
        val src = ShizukuBridge.CallAudioSource(context)
        return if (src.open()) src else null
    }

    private fun openMic(s: Session): PcmSource? {
        if (!isMicReady(s.context)) return null
        val latch = CountDownLatch(1)
        mainHandler.post {
            try {
                CallSessionBus.inCallService?.enterRecordingForeground()
                val prefs = DialerPrefs(s.context)
                if (CallSessionBus.audioRoute == CallAudioState.ROUTE_EARPIECE) {
                    if (prefs.recordAutoSpeaker) {
                        CallSessionBus.setSpeakerphone(true)
                    } else {
                        Toast.makeText(s.context, MSG_USE_SPEAKER, Toast.LENGTH_LONG).show()
                    }
                }
            } finally {
                latch.countDown()
            }
        }
        latch.await(2, TimeUnit.SECONDS)
        val src = MicPcmSource()
        return if (src.open()) src else null
    }

    private fun markRecording(s: Session, twoWay: Boolean) {
        mainHandler.post {
            if (session !== s) return@post
            isTwoWay = twoWay
            if (recordingSinceMs == 0L) recordingSinceMs = System.currentTimeMillis()
            CallSessionBus.notifyRecordingChanged()
        }
    }

    private fun notReadyMessage(context: Context): String =
        if (isMicReady(context)) {
            "Micro đang bận hoặc bị hệ thống chặn, chưa ghi âm được."
        } else {
            "Chưa bật ghi âm. Mở Cài đặt › Ghi âm cuộc gọi để thiết lập."
        }

    private const val FRAME_SAMPLES = 640
    private const val MAX_IDLE_READS = 8
    private const val DEAD_AFTER_MS = 5_000L
    private const val CALL_END_GRACE_MS = 500L
    private const val RELEASE_DELAY_MS = 4_000L
    private const val MIN_KEEP_MS = 1_000L
    private const val MSG_USE_SPEAKER =
        "Đang ghi bằng mic. Bật loa ngoài để bản ghi có rõ tiếng người bên kia."
    private const val MSG_INTERRUPTED = "Ghi âm bị gián đoạn."
    private const val MSG_SILENCED =
        "Hệ thống đang chặn thu tiếng nên không ghi âm được. Kiểm tra lại Cài đặt › Ghi âm cuộc gọi."
}
