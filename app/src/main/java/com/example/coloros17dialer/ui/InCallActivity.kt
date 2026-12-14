package com.example.coloros17dialer.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.telecom.Call
import android.telecom.TelecomManager
import android.telephony.SmsManager
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import com.example.coloros17dialer.core.data.TelecomRepository
import com.example.coloros17dialer.core.model.CallerAssessment
import com.example.coloros17dialer.core.model.CallerTrustLevel
import com.example.coloros17dialer.core.sensor.SmartCallGestureEngine
import com.example.coloros17dialer.core.storage.DialerPrefs
import com.example.coloros17dialer.service.CallSessionBus
import com.example.coloros17dialer.ui.glass.UnifiedGlassTokens

class InCallActivity : AppCompatActivity(), CallSessionBus.Listener, SmartCallGestureEngine.Callbacks {

    private lateinit var prefs: DialerPrefs
    private lateinit var repo: TelecomRepository
    private lateinit var palette: UnifiedGlassTokens.Palette
    private lateinit var gestureEngine: SmartCallGestureEngine

    private var proximityWakeLock: PowerManager.WakeLock? = null
    private var currentAssessment: CallerAssessment? = null
    private var rawNumber: String = ""

    private var isMuted = false
    private var isSpeaker = false
    private var isOnHold = false
    private var isPocketLocked = false
    private var lastPowerPressMs = 0L

    private lateinit var rootFrame: FrameLayout
    private lateinit var topCapsuleTv: TextView
    private lateinit var topCapsuleBox: LinearLayout
    private lateinit var tvCallerTitle: TextView
    private lateinit var tvCallerSubtitle: TextView
    private lateinit var sensorHintPill: TextView
    private lateinit var incomingControlsHost: LinearLayout
    private lateinit var activeControlsHost: LinearLayout

    private val timerHandler = Handler(Looper.getMainLooper())
    private val timerRunnable = object : Runnable {
        override fun run() {
            val start = CallSessionBus.callConnectedAtMs
            if (start > 0L) {
                val sec = ((System.currentTimeMillis() - start) / 1000L).coerceAtLeast(0L)
                val mm = sec / 60L
                val ss = sec % 60L
                topCapsuleTv.text = String.format("● %02d:%02d · HD Voice", mm, ss)
                timerHandler.postDelayed(this, 1000L)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        prefs = DialerPrefs(this)
        repo = TelecomRepository(this)
        palette = UnifiedGlassTokens.buildPalette(this, prefs)
        gestureEngine = SmartCallGestureEngine(this, this)

        acquireProximityWakeLock()
        buildUnifiedInCallUi()
        CallSessionBus.addListener(this)

        val call = CallSessionBus.activeCall
        val state = if (call != null) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) call.details.state else call.state
        } else Call.STATE_RINGING
        onCallUpdated(call, state)
    }

    override fun onDestroy() {
        timerHandler.removeCallbacks(timerRunnable)
        gestureEngine.stop()
        CallSessionBus.removeListener(this)
        releaseProximityWakeLock()
        super.onDestroy()
    }

    private fun acquireProximityWakeLock() {
        try {
            val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager
            if (pm != null && pm.isWakeLockLevelSupported(PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK)) {
                proximityWakeLock = pm.newWakeLock(
                    PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK,
                    "ColorOS17Dialer:ProximityLock"
                ).apply { acquire(60 * 60 * 1000L) }
            }
        } catch (_: Throwable) {
        }
    }

    private fun releaseProximityWakeLock() {
        try {
            if (proximityWakeLock?.isHeld == true) proximityWakeLock?.release()
        } catch (_: Throwable) {
        }
    }

    private fun dp(v: Float): Int = (v * resources.displayMetrics.density).toInt()

    private fun vibrateOnce(ms: Long = 22L) {
        try {
            val vib = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                (getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            }
            vib?.vibrate(VibrationEffect.createOneShot(ms, 110))
        } catch (_: Throwable) {
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun buildUnifiedInCallUi() {
        val d = resources.displayMetrics.density
        rootFrame = FrameLayout(this).apply {
            background = UnifiedGlassTokens.screenBackdrop(palette)
        }

        // 1. Top Punch-Hole Dynamic Glass Capsule (34dp height, identical to MainDialerActivity)
        topCapsuleBox = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(dp(16f), 0, dp(16f), 0)
            background = UnifiedGlassTokens.squircleGlassCard(palette, d, radiusDp = 18f)
        }
        topCapsuleTv = TextView(this).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(palette.textPrimary)
            text = "🛡 Khiên AI · Cuộc gọi đến"
        }
        topCapsuleBox.addView(topCapsuleTv)
        val capsuleLp = FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.WRAP_CONTENT,
            dp(34f),
            Gravity.TOP or Gravity.CENTER_HORIZONTAL
        ).apply { topMargin = dp(10f) }

        // 2. Centered Borderless Caller Identity Stack
        val centerInfo = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(24f), 0, dp(24f), 0)
        }
        tvCallerTitle = TextView(this).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 30f)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(palette.textPrimary)
            gravity = Gravity.CENTER
            text = "Đang kết nối..."
        }
        tvCallerSubtitle = TextView(this).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            setTextColor(palette.textSecondary)
            gravity = Gravity.CENTER
            setPadding(0, dp(6f), 0, dp(14f))
        }
        sensorHintPill = TextView(this).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setTextColor(palette.textPrimary)
            gravity = Gravity.CENTER
            setPadding(dp(14f), dp(7f), dp(14f), dp(7f))
            background = UnifiedGlassTokens.squircleGlassCard(palette, d, radiusDp = 16f)
            text = "📲 Lật úp tắt tiếng  ·  👂 Đưa lên tai bắt máy"
        }
        centerInfo.addView(tvCallerTitle)
        centerInfo.addView(tvCallerSubtitle)
        centerInfo.addView(sensorHintPill)

        val infoLp = FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.WRAP_CONTENT,
            Gravity.TOP or Gravity.CENTER_HORIZONTAL
        ).apply { topMargin = dp(116f) }

        // 3A. Symmetrical Incoming Call Gesture Capsule (26dp radius matching bottom dock)
        incomingControlsHost = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(20f), 0, dp(20f), dp(24f))
        }

        val gestureCapsule = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(8f), dp(8f), dp(8f), dp(8f))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(74f)
            )
            background = UnifiedGlassTokens.floatingDockCapsule(palette, d, radiusDp = 26f)
        }

        val btnDecline = TextView(this).apply {
            text = "✕ Từ chối"
            gravity = Gravity.CENTER
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(Color.WHITE)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f)
            background = UnifiedGlassTokens.solidPill(palette.accentCoral, d, radiusDp = 20f)
            setOnClickListener {
                if (isPocketLocked) return@setOnClickListener
                vibrateOnce(30L)
                CallSessionBus.declineOrDisconnect()
            }
        }

        val tvSlideHint = TextView(this).apply {
            text = "‹  Chạm / Đưa tai  ›"
            gravity = Gravity.CENTER
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            setTextColor(palette.textSecondary)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.15f)
        }

        val btnAnswer = TextView(this).apply {
            text = "📞 Trả lời"
            gravity = Gravity.CENTER
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(Color.WHITE)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f)
            background = UnifiedGlassTokens.solidPill(palette.accentEmerald, d, radiusDp = 20f)
            setOnClickListener {
                if (isPocketLocked) return@setOnClickListener
                vibrateOnce(20L)
                CallSessionBus.answerCall()
            }
        }

        // Swipe support across the gesture capsule too
        var downX = 0f
        gestureCapsule.setOnTouchListener { _, event ->
            if (isPocketLocked) return@setOnTouchListener true
            when (event.action) {
                MotionEvent.ACTION_DOWN -> { downX = event.x; false }
                MotionEvent.ACTION_UP -> {
                    val dx = event.x - downX
                    if (dx > dp(75f)) {
                        vibrateOnce(20L)
                        CallSessionBus.answerCall()
                        true
                    } else if (dx < -dp(75f)) {
                        vibrateOnce(30L)
                        CallSessionBus.declineOrDisconnect()
                        true
                    } else false
                }
                else -> false
            }
        }

        gestureCapsule.addView(btnDecline)
        gestureCapsule.addView(tvSlideHint)
        gestureCapsule.addView(btnAnswer)

        val btnQuickBlock = TextView(this).apply {
            text = "🛡 Chặn số ngay"
            gravity = Gravity.CENTER
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(palette.accentCoral)
            setPadding(dp(18f), dp(9f), dp(18f), dp(9f))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(12f) }
            background = UnifiedGlassTokens.squircleGlassCard(palette, d, radiusDp = 16f)
            setOnClickListener {
                vibrateOnce(35L)
                val norm = currentAssessment?.normalizedNumber ?: ""
                if (norm.isNotEmpty()) {
                    prefs.saveUserTag(norm, "Chặn nhanh khi gọi đến", CallerTrustLevel.SCAM_BLOCKED)
                }
                CallSessionBus.declineOrDisconnect()
            }
        }

        incomingControlsHost.addView(gestureCapsule)
        incomingControlsHost.addView(btnQuickBlock)

        // 3B. Symmetrical 3x2 Active In-Call Squircle Grid
        activeControlsHost = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(20f), 0, dp(20f), dp(24f))
            visibility = View.GONE
        }

        val gridSpec = listOf(
            listOf("🔊" to "Loa ngoài", "🎙" to "Tắt mic", "⊞" to "Bàn phím"),
            listOf("📝" to "Ghi chú", "📡" to "Loa tự động", "⏸" to "Giữ máy")
        )
        val tileViews = mutableMapOf<String, LinearLayout>()

        gridSpec.forEach { rowItems ->
            val r = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    dp(76f)
                ).apply { bottomMargin = dp(10f) }
            }
            rowItems.forEachIndexed { idx, (ic, label) ->
                val tile = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f).apply {
                        if (idx < 2) marginEnd = dp(10f)
                    }
                    background = UnifiedGlassTokens.squircleGlassCard(palette, d, radiusDp = 16f)
                    setOnClickListener {
                        vibrateOnce(15L)
                        handleActiveTileClick(label, tileViews)
                    }
                }
                tile.addView(TextView(this).apply {
                    text = ic
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
                    gravity = Gravity.CENTER
                })
                tile.addView(TextView(this).apply {
                    text = label
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
                    setTextColor(palette.textPrimary)
                    gravity = Gravity.CENTER
                    setPadding(0, dp(4f), 0, 0)
                })
                tileViews[label] = tile
                r.addView(tile)
            }
            activeControlsHost.addView(r)
        }

        // Highlight "Loa tự động" if enabled in prefs
        if (prefs.gestureSmartSpeakerFlat) {
            tileViews["Loa tự động"]?.background = UnifiedGlassTokens.squircleGlassCard(
                palette, d, radiusDp = 16f, tintColor = palette.accentCobalt, activeStrokeColor = palette.accentCobalt
            )
        }

        val btnHangup = TextView(this).apply {
            text = "📵 Kết thúc"
            gravity = Gravity.CENTER
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(Color.WHITE)
            layoutParams = LinearLayout.LayoutParams(dp(168f), dp(54f)).apply { topMargin = dp(8f) }
            background = UnifiedGlassTokens.solidPill(palette.accentCoral, d, radiusDp = 26f)
            setOnClickListener {
                vibrateOnce(28L)
                CallSessionBus.declineOrDisconnect()
            }
        }
        activeControlsHost.addView(btnHangup)

        val bottomLp = FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.WRAP_CONTENT,
            Gravity.BOTTOM
        )

        rootFrame.addView(topCapsuleBox, capsuleLp)
        rootFrame.addView(centerInfo, infoLp)
        rootFrame.addView(incomingControlsHost, bottomLp)
        rootFrame.addView(activeControlsHost, bottomLp)

        ViewCompat.setOnApplyWindowInsetsListener(rootFrame) { _, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            capsuleLp.topMargin = bars.top + dp(8f)
            incomingControlsHost.setPadding(dp(20f), 0, dp(20f), bars.bottom + dp(18f))
            activeControlsHost.setPadding(dp(20f), 0, dp(20f), bars.bottom + dp(18f))
            insets
        }

        setContentView(rootFrame)
    }

    private fun handleActiveTileClick(label: String, tiles: Map<String, LinearLayout>) {
        val d = resources.displayMetrics.density
        fun setTileActive(name: String, active: Boolean) {
            tiles[name]?.background = UnifiedGlassTokens.squircleGlassCard(
                palette, d, radiusDp = 16f,
                tintColor = if (active) palette.accentCobalt else null,
                activeStrokeColor = if (active) palette.accentCobalt else null
            )
        }
        when (label) {
            "Loa ngoài" -> {
                isSpeaker = !isSpeaker
                CallSessionBus.setSpeakerphone(this, isSpeaker)
                setTileActive("Loa ngoài", isSpeaker)
            }
            "Tắt mic" -> {
                isMuted = !isMuted
                CallSessionBus.toggleMute(this, isMuted)
                setTileActive("Tắt mic", isMuted)
            }
            "Giữ máy" -> {
                isOnHold = !isOnHold
                CallSessionBus.toggleHold(isOnHold)
                setTileActive("Giữ máy", isOnHold)
            }
            "Loa tự động" -> {
                val next = !prefs.gestureSmartSpeakerFlat
                prefs.gestureSmartSpeakerFlat = next
                setTileActive("Loa tự động", next)
            }
            "Ghi chú" -> {
                val norm = currentAssessment?.normalizedNumber ?: return
                val input = EditText(this).apply {
                    hint = "Ghi chú nhanh cho cuộc gọi này..."
                    setText(prefs.getCallNote(norm))
                }
                AlertDialog.Builder(this)
                    .setTitle("Ghi chú cuộc gọi")
                    .setView(input)
                    .setPositiveButton("Lưu") { _, _ ->
                        prefs.saveCallNote(norm, input.text.toString())
                        Toast.makeText(this, "Đã lưu ghi chú", Toast.LENGTH_SHORT).show()
                    }
                    .setNegativeButton("Đóng", null)
                    .show()
            }
            "Bàn phím" -> {
                val keys = arrayOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "*", "0", "#")
                AlertDialog.Builder(this)
                    .setTitle("Bàn phím tổng đài (DTMF)")
                    .setItems(keys) { _, idx ->
                        CallSessionBus.playDtmf(keys[idx].first())
                    }
                    .show()
            }
        }
    }

    override fun onCallUpdated(call: Call?, state: Int) {
        runOnUiThread {
            if (call == null || state == Call.STATE_DISCONNECTED) {
                gestureEngine.stop()
                finish()
                return@runOnUiThread
            }
            rawNumber = call.details?.handle?.schemeSpecificPart ?: ""
            val assessment = CallSessionBus.lastScreenedAssessment?.takeIf {
                it.normalizedNumber.isNotEmpty() && rawNumber.contains(it.normalizedNumber.takeLast(6))
            } ?: repo.evaluateNumber(rawNumber)
            currentAssessment = assessment

            val d = resources.displayMetrics.density
            val accent = UnifiedGlassTokens.trustAccentColor(assessment.trustLevel, palette)

            if (assessment.trustLevel == CallerTrustLevel.CONTACT) {
                tvCallerTitle.text = assessment.categoryLabel
                tvCallerSubtitle.text = "${assessment.displayNumber} · ${assessment.carrierName}"
            } else {
                tvCallerTitle.text = assessment.displayNumber
                tvCallerSubtitle.text = assessment.detailSubtitle
            }

            if (state == Call.STATE_RINGING) {
                incomingControlsHost.visibility = View.VISIBLE
                activeControlsHost.visibility = View.GONE
                sensorHintPill.visibility = View.VISIBLE
                topCapsuleTv.text = "🛡 ${assessment.categoryLabel}"
                topCapsuleBox.background = UnifiedGlassTokens.squircleGlassCard(
                    palette, d, radiusDp = 18f, tintColor = accent, activeStrokeColor = accent
                )

                val allowRaiseAnswer = prefs.gestureRaiseToAnswer &&
                    assessment.trustLevel != CallerTrustLevel.SCAM_BLOCKED &&
                    assessment.trustLevel != CallerTrustLevel.SUSPICIOUS_ANNOY

                sensorHintPill.text = if (allowRaiseAnswer) {
                    "📲 Lật úp tắt tiếng  ·  👂 Đưa lên tai bắt máy"
                } else {
                    "📲 Lật úp tắt tiếng  ·  ⚠ Cảnh báo số lạ"
                }

                gestureEngine.startForIncomingCall(
                    SmartCallGestureEngine.Config(
                        flipToSilence = prefs.gestureFlipToSilence,
                        raiseToAnswer = allowRaiseAnswer,
                        pickupReduceRing = prefs.gesturePickupReduceRing,
                        smartSpeakerFlat = prefs.gestureSmartSpeakerFlat,
                        shakeToDecline = prefs.gestureShakeToDecline,
                        pocketGuard = prefs.gesturePocketGuard
                    )
                )
            } else {
                incomingControlsHost.visibility = View.GONE
                activeControlsHost.visibility = View.VISIBLE
                sensorHintPill.visibility = View.GONE
                topCapsuleBox.background = UnifiedGlassTokens.squircleGlassCard(palette, d, radiusDp = 18f)
                timerHandler.removeCallbacks(timerRunnable)
                timerHandler.post(timerRunnable)

                gestureEngine.startForActiveCall(
                    SmartCallGestureEngine.Config(smartSpeakerFlat = prefs.gestureSmartSpeakerFlat)
                )
            }
        }
    }

    override fun onCallEnded(rawNumber: String, durationMs: Long, wasIncoming: Boolean) {
        runOnUiThread { finish() }
    }

    // --- 7 Smart Sensor Gesture Callbacks ---
    @SuppressLint("MissingPermission")
    override fun onFlipToSilence() {
        runOnUiThread {
            vibrateOnce(18L)
            try {
                val tm = getSystemService(Context.TELECOM_SERVICE) as? TelecomManager
                tm?.silenceRinger()
            } catch (_: Throwable) {
            }
            sensorHintPill.text = "🔇 Đã tắt tiếng chuông (Lật úp)"
        }
    }

    override fun onRaiseToEarAnswer() {
        runOnUiThread {
            vibrateOnce(20L)
            CallSessionBus.answerCall()
        }
    }

    override fun onPickupReduceRing() {
        runOnUiThread {
            try {
                val am = getSystemService(Context.AUDIO_SERVICE) as? AudioManager
                val cur = am?.getStreamVolume(AudioManager.STREAM_RING) ?: 0
                if (cur > 2) {
                    am?.setStreamVolume(AudioManager.STREAM_RING, 2, 0)
                }
            } catch (_: Throwable) {
            }
        }
    }

    override fun onSmartSpeakerChanged(enableSpeaker: Boolean) {
        runOnUiThread {
            isSpeaker = enableSpeaker
            CallSessionBus.setSpeakerphone(this, enableSpeaker)
        }
    }

    override fun onShakeToDecline() {
        runOnUiThread {
            vibrateOnce(35L)
            if (prefs.shakeDeclineAutoSms && rawNumber.isNotEmpty()) {
                try {
                    @Suppress("DEPRECATION")
                    SmsManager.getDefault().sendTextMessage(
                        rawNumber, null,
                        "Tôi đang bận, sẽ gọi lại cho bạn sau nhé.", null, null
                    )
                } catch (_: Throwable) {
                }
            }
            CallSessionBus.declineOrDisconnect()
        }
    }

    override fun onPocketStateChanged(inPocket: Boolean) {
        isPocketLocked = inPocket
        runOnUiThread {
            if (inPocket) {
                sensorHintPill.text = "🔒 Đang trong túi quần · Khóa chạm nhầm"
            }
        }
    }

    // Gesture #7: Hardware Volume Down = Silence Ringer; Double Power = Decline
    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (prefs.gestureHardwareKeyQuickSilence) {
            if (keyCode == KeyEvent.KEYCODE_VOLUME_DOWN || keyCode == KeyEvent.KEYCODE_VOLUME_UP) {
                onFlipToSilence()
                return true
            }
            if (keyCode == KeyEvent.KEYCODE_POWER) {
                val now = System.currentTimeMillis()
                if (now - lastPowerPressMs < 650L) {
                    CallSessionBus.declineOrDisconnect()
                    return true
                }
                lastPowerPressMs = now
            }
        }
        return super.onKeyDown(keyCode, event)
    }
}
