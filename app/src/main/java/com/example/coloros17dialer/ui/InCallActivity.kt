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
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import com.example.coloros17dialer.R
import com.example.coloros17dialer.core.data.TelecomRepository
import com.example.coloros17dialer.core.model.CallerAssessment
import com.example.coloros17dialer.core.model.CallerTrustLevel
import com.example.coloros17dialer.core.sensor.SmartCallGestureEngine
import com.example.coloros17dialer.core.data.SystemBlockedNumberSync
import com.example.coloros17dialer.core.storage.DialerPrefs
import com.example.coloros17dialer.core.voice.CallerVoiceAnnouncer
import com.example.coloros17dialer.service.CallSessionBus
import com.example.coloros17dialer.ui.glass.AudioWaveformView
import com.example.coloros17dialer.ui.glass.IncomingCallSliderView
import com.example.coloros17dialer.ui.glass.LiquidGlassBottomSheet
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
    private var isDtmfOpen = false
    private var lastPowerPressMs = 0L
    private val dtmfHistory = StringBuilder()

    private lateinit var rootFrame: FrameLayout
    private lateinit var shellCol: LinearLayout
    private lateinit var topCapsuleBox: LinearLayout
    private lateinit var topCapsuleIcon: ImageView
    private lateinit var topCapsuleTv: TextView
    private lateinit var waveLeft: AudioWaveformView
    private lateinit var waveRight: AudioWaveformView
    private lateinit var tvCallerTitle: TextView
    private lateinit var tvCallerSubtitle: TextView
    private lateinit var sensorHintBox: LinearLayout
    private lateinit var sensorHintTv: TextView
    private lateinit var incomingControlsHost: LinearLayout
    private lateinit var sliderView: IncomingCallSliderView
    private lateinit var activeControlsHost: LinearLayout
    private lateinit var activeGridContainer: LinearLayout
    private lateinit var inlineDtmfContainer: LinearLayout
    private lateinit var dtmfTypedTv: TextView

    private val timerHandler = Handler(Looper.getMainLooper())
    private val timerRunnable = object : Runnable {
        override fun run() {
            val start = CallSessionBus.callConnectedAtMs
            if (start > 0L) {
                val sec = ((System.currentTimeMillis() - start) / 1000L).coerceAtLeast(0L)
                val mm = sec / 60L
                val ss = sec % 60L
                topCapsuleTv.text = String.format("%02d:%02d · HD Voice", mm, ss)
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

        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = !palette.isDark
            isAppearanceLightNavigationBars = !palette.isDark
        }

        acquireProximityWakeLock()
        buildUnifiedInCallUi()
        CallSessionBus.addListener(this)

        val call = CallSessionBus.activeCall
        @Suppress("DEPRECATION")
        val state = if (call != null) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) call.details.state else call.state
        } else Call.STATE_RINGING
        onCallUpdated(call, state)
    }

    override fun onResume() {
        super.onResume()
        CallSessionBus.isInCallUiVisible = true
        CallSessionBus.hideFloatingCapsule()
    }

    override fun onStop() {
        super.onStop()
        CallSessionBus.isInCallUiVisible = false
        val call = CallSessionBus.activeCall
        val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager
        val screenIsOn = pm?.isInteractive != false
        if (call != null && !isFinishing && screenIsOn && prefs.floatingMiniCapsuleEnabled) {
            @Suppress("DEPRECATION")
            val st = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) call.details.state else call.state
            if (st != Call.STATE_DISCONNECTED) {
                val label = tvCallerTitle.text?.toString().orEmpty().ifBlank { "Đang gọi" }
                CallSessionBus.showFloatingCapsule(label)
            }
        }
    }

    override fun onDestroy() {
        CallSessionBus.isInCallUiVisible = false
        timerHandler.removeCallbacks(timerRunnable)
        if (::waveLeft.isInitialized) waveLeft.stopAnimating()
        if (::waveRight.isInitialized) waveRight.stopAnimating()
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
    private fun dpf(v: Float): Float = v * resources.displayMetrics.density

    private fun vecIcon(resId: Int, sizeDp: Float, tintColor: Int): ImageView =
        ImageView(this).apply {
            setImageResource(resId)
            setColorFilter(tintColor)
            scaleType = ImageView.ScaleType.FIT_CENTER
            layoutParams = LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp))
        }

    private fun vibrateOnce(ms: Long = 18L) {
        try {
            val vib = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                (getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            }
            vib?.vibrate(VibrationEffect.createOneShot(ms, 100))
        } catch (_: Throwable) {
        }
    }

    private fun buildUnifiedInCallUi() {
        val d = resources.displayMetrics.density
        rootFrame = FrameLayout(this).apply {
            background = UnifiedGlassTokens.screenBackdrop(palette)
        }

        shellCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
            setPadding(dp(20f), dp(40f), dp(20f), dp(24f))
        }

        // 1. Top Dynamic Liquid Glass Capsule with Dual Live Audio Waveforms (Matches 2ff5342f.jpeg!)
        topCapsuleBox = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14f), 0, dp(14f), 0)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                dp(34f)
            ).apply { topMargin = dp(6f) }
            background = UnifiedGlassTokens.glassCard(palette, d, radiusDp = 17f, isCapsuleDock = true)
            elevation = dpf(4f)
        }
        topCapsuleIcon = vecIcon(R.drawable.ic_shield_filled, 14f, palette.accentCobalt).apply {
            (layoutParams as LinearLayout.LayoutParams).marginEnd = dp(7f)
        }
        waveLeft = AudioWaveformView(this, palette.accentCobalt, phaseOffset = 0f).apply {
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(dp(30f), dp(18f)).apply { marginEnd = dp(6f) }
        }
        topCapsuleTv = TextView(this).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(palette.textPrimary)
            text = "Khiên AI · Cuộc gọi"
        }
        waveRight = AudioWaveformView(this, palette.accentCobalt, phaseOffset = 1.6f).apply {
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(dp(30f), dp(18f)).apply { marginStart = dp(6f) }
        }
        topCapsuleBox.addView(topCapsuleIcon)
        topCapsuleBox.addView(waveLeft)
        topCapsuleBox.addView(topCapsuleTv)
        topCapsuleBox.addView(waveRight)

        // 2. Centered Caller Identity Stack
        val infoSection = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f
            ).apply { topMargin = dp(42f) }
        }

        tvCallerTitle = TextView(this).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 32f)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            letterSpacing = 0.02f
            setTextColor(palette.textPrimary)
            gravity = Gravity.CENTER
            text = "Đang kết nối..."
        }
        tvCallerSubtitle = TextView(this).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f)
            setTextColor(palette.textSecondary)
            gravity = Gravity.CENTER
            setPadding(0, dp(6f), 0, dp(16f))
        }

        sensorHintBox = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14f), dp(7f), dp(14f), dp(7f))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
            background = UnifiedGlassTokens.glassCard(palette, d, radiusDp = 16f)
        }
        sensorHintBox.addView(vecIcon(R.drawable.ic_gesture_flip, 14f, palette.textSecondary).apply {
            (layoutParams as LinearLayout.LayoutParams).marginEnd = dp(6f)
        })
        sensorHintTv = TextView(this).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setTextColor(palette.textPrimary)
            text = "Lật úp tắt tiếng  ·  Đưa lên tai bắt máy"
        }
        sensorHintBox.addView(sensorHintTv)

        infoSection.addView(tvCallerTitle)
        infoSection.addView(tvCallerSubtitle)
        infoSection.addView(sensorHintBox)

        // 3A. Incoming Call Sliding Glass Capsule
        incomingControlsHost = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }

        sliderView = IncomingCallSliderView(
            context = this,
            palette = palette,
            onAnswer = {
                vibrateOnce(18L)
                CallSessionBus.answerCall()
            },
            onDecline = {
                vibrateOnce(28L)
                CallSessionBus.declineOrDisconnect()
            }
        )
        incomingControlsHost.addView(
            sliderView,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        )

        val btnQuickBlock = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(dp(16f), dp(8f), dp(16f), dp(8f))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(8f) }
            background = UnifiedGlassTokens.glassCard(palette, d, radiusDp = 16f)
            addView(vecIcon(R.drawable.ic_nav_shield, 14f, palette.textSecondary).apply {
                (layoutParams as LinearLayout.LayoutParams).marginEnd = dp(6f)
            })
            addView(TextView(this@InCallActivity).apply {
                text = "Chặn số ngay"
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                setTextColor(palette.textPrimary)
            })
            setOnClickListener {
                vibrateOnce(30L)
                val norm = currentAssessment?.normalizedNumber ?: ""
                if (norm.isNotEmpty()) {
                    prefs.saveUserTag(norm, "Chặn nhanh khi gọi đến", CallerTrustLevel.SCAM_BLOCKED)
                    if (prefs.autoSyncSystemBlocked) SystemBlockedNumberSync.pushNumberToSystem(this@InCallActivity, norm)
                }
                CallSessionBus.declineOrDisconnect()
            }
        }
        UnifiedGlassTokens.attachSpringPress(btnQuickBlock)
        incomingControlsHost.addView(btnQuickBlock)

        // 3B. Active In-Call 3x2 Glass Grid + Inline 3x4 Liquid Glass DTMF Keypad
        activeControlsHost = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
            visibility = View.GONE
        }

        activeGridContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }

        val gridSpec = listOf(
            listOf(
                R.drawable.ic_call_speaker to "Loa ngoài",
                R.drawable.ic_call_mic_off to "Tắt mic",
                R.drawable.ic_nav_keypad to "Bàn phím"
            ),
            listOf(
                R.drawable.ic_call_note to "Ghi chú",
                R.drawable.ic_call_auto_speaker to "Loa tự động",
                R.drawable.ic_call_hold to "Giữ máy"
            )
        )
        val tileViews = mutableMapOf<String, LinearLayout>()

        gridSpec.forEach { rowItems ->
            val r = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    dp(84f)
                ).apply { bottomMargin = dp(12f) }
            }
            rowItems.forEachIndexed { idx, (iconRes, label) ->
                val tile = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f).apply {
                        if (idx < 2) marginEnd = dp(12f)
                    }
                    background = UnifiedGlassTokens.glassCard(palette, d, radiusDp = 18f)
                    setOnClickListener {
                        vibrateOnce(14L)
                        handleActiveTileClick(label, tileViews)
                    }
                }
                UnifiedGlassTokens.attachSpringPress(tile)
                tile.addView(vecIcon(iconRes, 24f, palette.textPrimary))
                tile.addView(TextView(this).apply {
                    text = label
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
                    typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                    setTextColor(palette.textSecondary)
                    gravity = Gravity.CENTER
                    setPadding(0, dp(7f), 0, 0)
                })
                tileViews[label] = tile
                r.addView(tile)
            }
            activeGridContainer.addView(r)
        }

        if (prefs.gestureSmartSpeakerFlat) {
            tileViews["Loa tự động"]?.background = UnifiedGlassTokens.glassCard(
                palette, d, radiusDp = 18f, tintColor = palette.accentCobalt, tintStrength = 0.30f
            )
        }

        inlineDtmfContainer = buildInlineDtmfKeypad(d)
        inlineDtmfContainer.visibility = View.GONE

        val btnHangup = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(dp(92f), dp(66f)).apply { topMargin = dp(14f) }
            background = UnifiedGlassTokens.luminousActionButton(
                palette.accentCoral, palette.accentCoralDeep, d, radiusDp = 22f
            )
            elevation = dpf(8f)
            addView(vecIcon(R.drawable.ic_phone_end, 22f, Color.WHITE))
            addView(TextView(this@InCallActivity).apply {
                text = "Kết thúc"
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
                typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                setTextColor(Color.WHITE)
                setPadding(0, dp(2f), 0, 0)
            })
            setOnClickListener {
                vibrateOnce(26L)
                CallSessionBus.declineOrDisconnect()
            }
        }
        UnifiedGlassTokens.attachSpringPress(btnHangup)

        activeControlsHost.addView(activeGridContainer)
        activeControlsHost.addView(inlineDtmfContainer)
        activeControlsHost.addView(btnHangup)

        val topHeaderBar = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(6f) }
        }
        (topCapsuleBox.layoutParams as? LinearLayout.LayoutParams)?.topMargin = 0
        topHeaderBar.addView(
            topCapsuleBox,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                dp(34f),
                Gravity.CENTER
            )
        )
        val btnMinimize = FrameLayout(this).apply {
            layoutParams = FrameLayout.LayoutParams(dp(34f), dp(34f), Gravity.END or Gravity.CENTER_VERTICAL)
            background = UnifiedGlassTokens.glassCard(palette, d, radiusDp = 17f, isCapsuleDock = true)
            addView(
                vecIcon(R.drawable.ic_minimize_pip, 16f, palette.textPrimary),
                FrameLayout.LayoutParams(dp(16f), dp(16f), Gravity.CENTER)
            )
            setOnClickListener {
                vibrateOnce(14L)
                if (!android.provider.Settings.canDrawOverlays(this@InCallActivity)) {
                    Toast.makeText(
                        this@InCallActivity,
                        "Cấp quyền 'Hiển thị trên ứng dụng khác' trong tab Khiên để dùng Viên thuốc nổi.",
                        Toast.LENGTH_LONG
                    ).show()
                } else {
                    val label = tvCallerTitle.text?.toString().orEmpty().ifBlank { "Đang gọi" }
                    CallSessionBus.showFloatingCapsule(label)
                    moveTaskToBack(true)
                }
            }
        }
        UnifiedGlassTokens.attachSpringPress(btnMinimize)
        topHeaderBar.addView(btnMinimize)
        shellCol.addView(topHeaderBar)
        shellCol.addView(infoSection)
        shellCol.addView(incomingControlsHost)
        shellCol.addView(activeControlsHost)
        rootFrame.addView(shellCol)

        ViewCompat.setOnApplyWindowInsetsListener(rootFrame) { _, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            shellCol.setPadding(dp(20f), bars.top + dp(6f), dp(20f), bars.bottom + dp(20f))
            shellCol.requestLayout()
            insets
        }

        setContentView(rootFrame)
        ViewCompat.requestApplyInsets(rootFrame)
    }

    private fun buildInlineDtmfKeypad(d: Float): LinearLayout {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }

        val topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(36f)
            ).apply { bottomMargin = dp(8f) }
        }
        dtmfTypedTv = TextView(this).apply {
            text = "Bàn phím tổng đài"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(palette.textPrimary)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val btnHide = TextView(this).apply {
            text = "Ẩn bàn phím"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(palette.accentCobalt)
            setPadding(dp(12f), dp(6f), dp(12f), dp(6f))
            background = UnifiedGlassTokens.glassCard(palette, d, radiusDp = 14f)
            setOnClickListener {
                vibrateOnce(12L)
                isDtmfOpen = false
                inlineDtmfContainer.visibility = View.GONE
                activeGridContainer.visibility = View.VISIBLE
            }
        }
        topBar.addView(dtmfTypedTv)
        topBar.addView(btnHide)
        box.addView(topBar)

        val rows = listOf(
            listOf("1", "2", "3"),
            listOf("4", "5", "6"),
            listOf("7", "8", "9"),
            listOf("*", "0", "#")
        )
        for (row in rows) {
            val r = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    dp(52f)
                ).apply { bottomMargin = dp(8f) }
            }
            row.forEachIndexed { idx, ch ->
                val key = TextView(this).apply {
                    text = ch
                    gravity = Gravity.CENTER
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 21f)
                    typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                    setTextColor(palette.textPrimary)
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f).apply {
                        if (idx < 2) marginEnd = dp(8f)
                    }
                    background = UnifiedGlassTokens.glassCard(palette, d, radiusDp = 15f)
                    setOnClickListener {
                        vibrateOnce(12L)
                        CallSessionBus.playDtmf(ch.first())
                        dtmfHistory.append(ch)
                        dtmfTypedTv.text = dtmfHistory.toString()
                    }
                }
                UnifiedGlassTokens.attachSpringPress(key)
                r.addView(key)
            }
            box.addView(r)
        }
        return box
    }

    private fun handleActiveTileClick(label: String, tiles: Map<String, LinearLayout>) {
        val d = resources.displayMetrics.density
        fun setTileActive(name: String, active: Boolean) {
            tiles[name]?.background = UnifiedGlassTokens.glassCard(
                palette, d, radiusDp = 18f,
                tintColor = if (active) palette.accentCobalt else null,
                tintStrength = 0.30f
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
            "Bàn phím" -> {
                isDtmfOpen = !isDtmfOpen
                activeGridContainer.visibility = if (isDtmfOpen) View.GONE else View.VISIBLE
                inlineDtmfContainer.visibility = if (isDtmfOpen) View.VISIBLE else View.GONE
            }
            "Ghi chú" -> {
                val norm = currentAssessment?.normalizedNumber ?: return
                LiquidGlassBottomSheet.showTextInput(
                    context = this,
                    palette = palette,
                    title = "Ghi chú cuộc gọi",
                    subtitle = "Lưu nhanh thông tin quan trọng cho số ${currentAssessment?.displayNumber ?: norm}",
                    hint = "Nhập nội dung ghi chú...",
                    initialText = prefs.getCallNote(norm),
                    confirmLabel = "Lưu ghi chú"
                ) { note ->
                    prefs.saveCallNote(norm, note)
                    Toast.makeText(this, "Đã lưu ghi chú cuộc gọi", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    override fun onCallUpdated(call: Call?, state: Int) {
        runOnUiThread {
            if (call == null || state == Call.STATE_DISCONNECTED) {
                waveLeft.stopAnimating()
                waveRight.stopAnimating()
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

            // Adaptive Silk Aurora Ambient Tint on top bloom (Amber for Spam, Emerald for Shipper/Bank!)
            val ambientBloomTint = when (assessment.trustLevel) {
                CallerTrustLevel.SUSPICIOUS_ANNOY -> palette.accentAmber
                CallerTrustLevel.SCAM_BLOCKED -> palette.accentCoral
                CallerTrustLevel.VERIFIED_UTILITY -> palette.accentEmerald
                else -> null
            }
            rootFrame.background = UnifiedGlassTokens.screenBackdrop(palette, ambientBloomTint)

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
                sensorHintBox.visibility = View.VISIBLE

                topCapsuleIcon.visibility = View.VISIBLE
                waveLeft.visibility = View.GONE
                waveRight.visibility = View.GONE
                waveLeft.stopAnimating()
                waveRight.stopAnimating()

                topCapsuleTv.text = assessment.categoryLabel
                topCapsuleIcon.setColorFilter(accent)
                topCapsuleBox.background = UnifiedGlassTokens.glassCard(
                    palette, d, radiusDp = 17f, tintColor = accent, tintStrength = 0.28f, isCapsuleDock = true
                )

                val allowRaiseAnswer = prefs.gestureRaiseToAnswer &&
                    assessment.trustLevel != CallerTrustLevel.SCAM_BLOCKED &&
                    assessment.trustLevel != CallerTrustLevel.SUSPICIOUS_ANNOY

                sensorHintTv.text = if (allowRaiseAnswer) {
                    "Lật úp tắt tiếng  ·  Đưa lên tai bắt máy"
                } else {
                    "Lật úp tắt tiếng  ·  Cảnh báo số nghi vấn"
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
                sensorHintBox.visibility = View.GONE

                topCapsuleIcon.visibility = View.GONE
                waveLeft.visibility = View.VISIBLE
                waveRight.visibility = View.VISIBLE
                waveLeft.startAnimating()
                waveRight.startAnimating()

                topCapsuleBox.background = UnifiedGlassTokens.glassCard(palette, d, radiusDp = 17f, isCapsuleDock = true)
                timerHandler.removeCallbacks(timerRunnable)
                if (CallSessionBus.callConnectedAtMs > 0L) {
                    timerHandler.post(timerRunnable)
                } else {
                    topCapsuleTv.text = when (state) {
                        Call.STATE_DIALING -> "Đang gọi đi..."
                        Call.STATE_CONNECTING -> "Đang kết nối..."
                        Call.STATE_HOLDING -> "Đang giữ máy"
                        else -> "HD Voice"
                    }
                }

                gestureEngine.startForActiveCall(
                    SmartCallGestureEngine.Config(smartSpeakerFlat = prefs.gestureSmartSpeakerFlat)
                )
            }
        }
    }

    override fun onCallEnded(rawNumber: String, durationMs: Long, wasIncoming: Boolean) {
        runOnUiThread { finish() }
    }

    @SuppressLint("MissingPermission")
    override fun onFlipToSilence() {
        CallerVoiceAnnouncer.stop()
        runOnUiThread {
            vibrateOnce(18L)
            try {
                (getSystemService(Context.TELECOM_SERVICE) as? TelecomManager)?.silenceRinger()
            } catch (_: Throwable) {
            }
            sensorHintTv.text = "Đã tắt tiếng chuông (Lật úp)"
        }
    }

    override fun onRaiseToEarAnswer() {
        runOnUiThread {
            vibrateOnce(18L)
            CallSessionBus.answerCall()
        }
    }

    override fun onPickupReduceRing() {
        runOnUiThread {
            try {
                val am = getSystemService(Context.AUDIO_SERVICE) as? AudioManager
                val cur = am?.getStreamVolume(AudioManager.STREAM_RING) ?: 0
                if (cur > 2) am?.setStreamVolume(AudioManager.STREAM_RING, 2, 0)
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
            vibrateOnce(30L)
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
        sliderView.isLockedInPocket = inPocket
        runOnUiThread {
            if (inPocket) sensorHintTv.text = "Đang trong túi quần · Khóa chạm nhầm"
        }
    }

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
