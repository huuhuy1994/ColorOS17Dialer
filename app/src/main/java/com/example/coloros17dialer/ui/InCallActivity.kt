package com.example.coloros17dialer.ui

import android.annotation.SuppressLint
import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.Settings
import android.telecom.Call
import android.telecom.CallAudioState
import android.telecom.TelecomManager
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
import androidx.dynamicanimation.animation.DynamicAnimation
import com.example.coloros17dialer.R
import com.example.coloros17dialer.core.data.TelecomRepository
import com.example.coloros17dialer.core.model.CallerAssessment
import com.example.coloros17dialer.core.model.CallerTrustLevel
import com.example.coloros17dialer.core.poster.ContactPosterStore
import com.example.coloros17dialer.core.record.CallRecorder
import com.example.coloros17dialer.core.sensor.SmartCallGestureEngine
import com.example.coloros17dialer.core.spam.VietnamesePhoneClassifier
import com.example.coloros17dialer.core.util.DialCodes
import com.example.coloros17dialer.core.util.VipFlashController
import com.example.coloros17dialer.core.util.formatCallDuration
import com.example.coloros17dialer.core.storage.DialerPrefs
import com.example.coloros17dialer.core.voice.CallerVoiceAnnouncer
import com.example.coloros17dialer.service.CallSessionBus
import com.example.coloros17dialer.ui.glass.CircleBitmapDrawable
import com.example.coloros17dialer.ui.glass.AudioWaveformView
import com.example.coloros17dialer.ui.glass.IncomingCallSliderView
import com.example.coloros17dialer.ui.glass.LiquidGlassBottomSheet
import com.example.coloros17dialer.ui.glass.LiveAudioRibbonWaveView
import com.example.coloros17dialer.ui.glass.ShieldMedallionView
import com.example.coloros17dialer.ui.glass.UnifiedGlassTokens
import java.util.concurrent.Executors

class InCallActivity : AppCompatActivity(), CallSessionBus.Listener, SmartCallGestureEngine.Callbacks {

    private lateinit var prefs: DialerPrefs
    private lateinit var repo: TelecomRepository
    private lateinit var palette: UnifiedGlassTokens.Palette
    private lateinit var gestureEngine: SmartCallGestureEngine
    private lateinit var vipFlash: VipFlashController

    private var sensorManager: SensorManager? = null
    private var parallaxTiltX = 0f
    private var parallaxTiltY = 0f
    private var driveCountdownSec = 0
    private var lastLoadedPosterNorm = ""
    private var lastLoadedContextNorm = ""
    private var privacyRevealedForCall = false
    private val bgContextExecutor = Executors.newSingleThreadExecutor()

    private lateinit var secondaryCallBanner: LinearLayout
    private lateinit var secondaryCallTitleTv: TextView
    private lateinit var secondaryCallStateTv: TextView
    private lateinit var btnMergeSecondary: TextView
    private lateinit var btnSwapSecondary: TextView
    private lateinit var preCallContextBox: LinearLayout
    private lateinit var preCallContextTv: TextView
    private lateinit var privacyUnlockBtn: LinearLayout

    private lateinit var posterBgView: ImageView
    private lateinit var posterVeilView: View
    private lateinit var driveBannerBox: LinearLayout
    private lateinit var driveBannerTv: TextView

    private val driveAutoAnswerRunnable = object : Runnable {
        override fun run() {
            if (driveCountdownSec <= 0) {
                driveBannerBox.visibility = View.GONE
                CallSessionBus.answerCall()
                return
            }
            driveBannerTv.text = "Chế độ Lái xe · Tự nghe sau ${driveCountdownSec}s (Chạm hủy)"
            driveCountdownSec--
            timerHandler.postDelayed(this, 1000L)
        }
    }

    private val parallaxListener = object : SensorEventListener {
        override fun onSensorChanged(event: SensorEvent) {
            if (!::posterBgView.isInitialized || !::medallionView.isInitialized) return
            val targetX = (event.values[0] / 9.81f).coerceIn(-0.6f, 0.6f)
            val targetY = ((event.values[1] - 5.5f) / 9.81f).coerceIn(-0.6f, 0.6f)
            parallaxTiltX += (targetX - parallaxTiltX) * 0.14f
            parallaxTiltY += (targetY - parallaxTiltY) * 0.14f
            val d = resources.displayMetrics.density
            if (posterBgView.visibility == View.VISIBLE) {
                posterBgView.translationX = -parallaxTiltX * 18f * d
                posterBgView.translationY = parallaxTiltY * 14f * d
            }
            medallionView.translationX = parallaxTiltX * 7f * d
            medallionView.translationY = -parallaxTiltY * 5f * d
        }
        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
    }

    private var currentAssessment: CallerAssessment? = null
    /** Tên của các số đã tra trong màn hình này, để mỗi lần cập nhật không phải hỏi lại danh bạ. */
    private val secondaryNames = HashMap<String, String>()
    private var rawNumber: String = ""
    private var lastAppliedTrustLevel: CallerTrustLevel? = null
    private var lastUiMode: Int = 0 // 0=init, 1=ringing, 2=active

    private var isDtmfOpen = false
    private val tileViews = LinkedHashMap<String, LinearLayout>()
    private var gestureMode = ""
    private var simPickerShownFor: Call? = null
    private var endingShown = false
    private val finishAfterEnd = Runnable { finish() }
    private var lastPowerPressMs = 0L
    private var savedRingVolumeBeforePickup: Int? = null
    private val dtmfHistory = StringBuilder()

    private lateinit var rootFrame: FrameLayout
    private lateinit var shellCol: LinearLayout
    private lateinit var topCapsuleBox: LinearLayout
    private lateinit var topCapsuleIcon: ImageView
    private lateinit var topCapsuleTv: TextView
    private lateinit var waveLeft: AudioWaveformView
    private lateinit var waveRight: AudioWaveformView

    private lateinit var medallionView: ShieldMedallionView
    private var callerAvatar: TextView? = null
    private var photoLookupNumber: String? = null
    private var maskCallerPhoto = false
    private lateinit var liveRibbonWave: LiveAudioRibbonWaveView
    private lateinit var tvCallerTitle: TextView
    private lateinit var titleBadgeIcon: ImageView
    private lateinit var tvCallerSubtitle: TextView
    private lateinit var trustPillBox: LinearLayout
    private lateinit var trustPillIcon: ImageView
    private lateinit var trustPillTv: TextView

    private lateinit var sensorHintBox: LinearLayout
    private lateinit var sensorHintTv: TextView
    private var quickTrustBtn: View? = null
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
            if (start > 0L && !endingShown) {
                topCapsuleTv.text = buildString {
                    append(formatCallDuration(System.currentTimeMillis() - start))
                    val call = CallSessionBus.activeCall
                    when {
                        CallSessionBus.getStateOf(call) == Call.STATE_HOLDING -> append(" · Đang giữ máy")
                        call?.details?.hasProperty(Call.Details.PROPERTY_HIGH_DEF_AUDIO) == true -> append(" · HD Voice")
                    }
                }
                updateRecordTile()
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
        volumeControlStream = AudioManager.STREAM_VOICE_CALL

        prefs = DialerPrefs(this)
        repo = TelecomRepository(this)
        palette = UnifiedGlassTokens.buildPalette(this, prefs)
        gestureEngine = SmartCallGestureEngine(this, this)
        vipFlash = VipFlashController(this)
        sensorManager = getSystemService(Context.SENSOR_SERVICE) as? SensorManager

        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = !palette.isDark
            isAppearanceLightNavigationBars = !palette.isDark
        }

        buildUnifiedInCallUi()
        CallSessionBus.addListener(this)

        val call = CallSessionBus.activeCall
        onCallUpdated(call, CallSessionBus.getStateOf(call))
        answerIfRequested(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val call = CallSessionBus.activeCall
        onCallUpdated(call, CallSessionBus.getStateOf(call))
        answerIfRequested(intent)
    }

    /** Bấm "Nghe" trên thông báo cuộc gọi đến. */
    private fun answerIfRequested(intent: Intent?) {
        if (intent?.getBooleanExtra(EXTRA_ANSWER_NOW, false) != true) return
        intent.removeExtra(EXTRA_ANSWER_NOW)
        val ringing = CallSessionBus.allCalls.firstOrNull { CallSessionBus.getStateOf(it) == Call.STATE_RINGING }
        if (ringing != null) CallSessionBus.answerCall(ringing)
    }

    override fun onStart() {
        super.onStart()
        CallSessionBus.updateInCallUiVisible(this, true)
        CallSessionBus.hideFloatingCapsule()
        CallSessionBus.hideHeadsUpBanner()
    }

    override fun onResume() {
        super.onResume()
        refreshTiles()
        if (prefs.gyroParallaxEnabled) {
            val acc = sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
            if (acc != null) {
                sensorManager?.registerListener(parallaxListener, acc, SensorManager.SENSOR_DELAY_GAME)
            }
        }
    }

    override fun onPause() {
        sensorManager?.unregisterListener(parallaxListener)
        super.onPause()
    }

    override fun onStop() {
        super.onStop()
        CallSessionBus.updateInCallUiVisible(this, false)
        val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager
        val screenIsOn = pm?.isInteractive != false
        val call = CallSessionBus.activeCall
        // Main được onResume trước khi màn hình gọi onStop, nên phải kiểm tra cờ này.
        if (call != null && screenIsOn && prefs.floatingMiniCapsuleEnabled && !CallSessionBus.isMainUiVisible) {
            if (CallSessionBus.hasLiveCall()) {
                val label = tvCallerTitle.text?.toString().orEmpty().ifBlank { "Đang gọi" }
                CallSessionBus.showFloatingCapsule(label)
            }
        }
    }

    override fun onDestroy() {
        CallSessionBus.updateInCallUiVisible(this, false)
        timerHandler.removeCallbacks(finishAfterEnd)
        timerHandler.removeCallbacks(timerRunnable)
        timerHandler.removeCallbacks(driveAutoAnswerRunnable)
        if (::vipFlash.isInitialized) vipFlash.stop()
        if (::waveLeft.isInitialized) waveLeft.stopAnimating()
        if (::waveRight.isInitialized) waveRight.stopAnimating()
        if (::medallionView.isInitialized) medallionView.stopPulse()
        if (::liveRibbonWave.isInitialized) liveRibbonWave.stopAnimating()
        bgContextExecutor.shutdownNow()
        gestureEngine.stop()
        CallSessionBus.removeListener(this)
        restoreRingVolumeIfReduced()
        super.onDestroy()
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

    private fun vibrateOnce(ms: Long = 16L) {
        try {
            val vib = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                (getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            }
            vib?.vibrate(VibrationEffect.createOneShot(ms, 95))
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
            setPadding(dp(18f), dp(38f), dp(18f), dp(22f))
        }

        // 1. Top Dynamic Liquid Glass Capsule + Right Minimize Floating Capsule Orb
        val topHeaderBar = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(4f) }
        }

        topCapsuleBox = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14f), 0, dp(14f), 0)
            background = UnifiedGlassTokens.glassCard(palette, d, radiusDp = 17f, isCapsuleDock = true)
            elevation = dpf(4f)
        }
        topCapsuleIcon = vecIcon(R.drawable.ic_shield_filled, 14f, palette.accentEmerald).apply {
            (layoutParams as LinearLayout.LayoutParams).marginEnd = dp(7f)
        }
        waveLeft = AudioWaveformView(this, palette.accentEmerald, phaseOffset = 0f).apply {
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(dp(28f), dp(16f)).apply { marginEnd = dp(6f) }
        }
        topCapsuleTv = TextView(this).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(palette.textPrimary)
            text = "Khiên AI · Cuộc gọi"
        }
        waveRight = AudioWaveformView(this, palette.accentEmerald, phaseOffset = 1.6f).apply {
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(dp(28f), dp(16f)).apply { marginStart = dp(6f) }
        }
        topCapsuleBox.addView(topCapsuleIcon)
        topCapsuleBox.addView(waveLeft)
        topCapsuleBox.addView(topCapsuleTv)
        topCapsuleBox.addView(waveRight)

        topHeaderBar.addView(
            topCapsuleBox,
            FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, dp(34f), Gravity.CENTER)
        )

        val btnMinimize = FrameLayout(this).apply {
            contentDescription = "Thu nhỏ cuộc gọi"
            layoutParams = FrameLayout.LayoutParams(dp(34f), dp(34f), Gravity.END or Gravity.CENTER_VERTICAL)
            background = UnifiedGlassTokens.glassCard(palette, d, radiusDp = 17f, isCapsuleDock = true)
            addView(
                vecIcon(R.drawable.ic_minimize_pip, 16f, palette.textPrimary),
                FrameLayout.LayoutParams(dp(16f), dp(16f), Gravity.CENTER)
            )
            setOnClickListener {
                vibrateOnce(14L)
                if (!Settings.canDrawOverlays(this@InCallActivity)) {
                    Toast.makeText(
                        this@InCallActivity,
                        "Hãy cho phép 'Hiển thị trên ứng dụng khác' trong Cài đặt để dùng viên thuốc nổi.",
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

        // 2. Center Hero Section: Glowing 3D Shield Medallion + Caller Title + Trust Badge + Dual-Ribbon Live Audio Wave!
        val heroSection = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        }

        medallionView = ShieldMedallionView(this, palette.accentEmerald).apply {
            layoutParams = LinearLayout.LayoutParams(dp(128f), dp(128f)).apply { bottomMargin = dp(10f) }
        }
        medallionView.startPulse()

        // Title + inline Verified/Warning seal icon
        val titleRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }
        tvCallerTitle = TextView(this).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 30f)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            letterSpacing = 0.01f
            setTextColor(palette.textPrimary)
            gravity = Gravity.CENTER
            text = "Đang kết nối..."
            maxLines = 2
            ellipsize = android.text.TextUtils.TruncateAt.END
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }
        titleBadgeIcon = vecIcon(R.drawable.ic_verified_seal, 22f, palette.accentEmerald).apply {
            (layoutParams as LinearLayout.LayoutParams).marginStart = dp(7f)
        }
        titleRow.addView(tvCallerTitle)
        titleRow.addView(titleBadgeIcon)

        tvCallerSubtitle = TextView(this).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            setTextColor(palette.textSecondary)
            gravity = Gravity.CENTER
            setPadding(0, dp(4f), 0, dp(10f))
        }

        // Semantic Verified / Warning / Scam Micro-Pill
        trustPillBox = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12f), dp(5f), dp(12f), dp(5f))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
            background = UnifiedGlassTokens.glassCard(palette, d, radiusDp = 14f, tintColor = palette.accentEmerald, tintStrength = 0.28f)
        }
        trustPillIcon = vecIcon(R.drawable.ic_status_verified, 13f, palette.accentEmerald).apply {
            (layoutParams as LinearLayout.LayoutParams).marginEnd = dp(6f)
        }
        trustPillTv = TextView(this).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            letterSpacing = 0.04f
            setTextColor(palette.accentEmerald)
            text = "ĐÃ XÁC MINH"
        }
        trustPillBox.addView(trustPillIcon)
        trustPillBox.addView(trustPillTv)

        // Full-Width Dual-Ribbon 120Hz Live Audio Wave Visualizer (shown smoothly during active calls!)
        liveRibbonWave = LiveAudioRibbonWaveView(this, palette.accentEmerald).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(74f)
            ).apply {
                topMargin = dp(12f)
                bottomMargin = dp(6f)
            }
            visibility = View.INVISIBLE
        }

        val emblemFrame = FrameLayout(this).apply { layoutParams = medallionView.layoutParams }
        emblemFrame.addView(
            medallionView,
            FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
        )
        val avatarView = TextView(this).apply {
            gravity = Gravity.CENTER
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 38f)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(Color.WHITE)
            background = UnifiedGlassTokens.glassCard(
                palette, d, radiusDp = 48f, tintColor = palette.accentEmerald, tintStrength = 0.7f
            )
            visibility = View.GONE
        }
        emblemFrame.addView(avatarView, FrameLayout.LayoutParams(dp(96f), dp(96f), Gravity.CENTER))
        callerAvatar = avatarView
        heroSection.addView(emblemFrame)
        heroSection.addView(titleRow)
        heroSection.addView(tvCallerSubtitle)
        preCallContextBox = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12f), dp(6f), dp(12f), dp(6f))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(8f) }
            background = UnifiedGlassTokens.glassCard(palette, d, radiusDp = 14f)
            visibility = View.GONE
        }
        preCallContextBox.addView(vecIcon(R.drawable.ic_call_note, 13f, palette.textSecondary).apply {
            (layoutParams as LinearLayout.LayoutParams).marginEnd = dp(6f)
        })
        preCallContextTv = TextView(this).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            setTextColor(palette.textSecondary)
            maxLines = 2
            gravity = Gravity.CENTER
        }
        preCallContextBox.addView(preCallContextTv)

        privacyUnlockBtn = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(dp(14f), dp(7f), dp(14f), dp(7f))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(8f) }
            background = UnifiedGlassTokens.glassCard(palette, d, radiusDp = 15f, tintColor = palette.accentCobalt, tintStrength = 0.28f)
            visibility = View.GONE
            addView(vecIcon(R.drawable.ic_lock_privacy, 14f, Color.WHITE).apply {
                (layoutParams as LinearLayout.LayoutParams).marginEnd = dp(6f)
            })
            addView(TextView(this@InCallActivity).apply {
                text = "Mở khóa để xem người gọi"
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                setTextColor(Color.WHITE)
            })
            setOnClickListener {
                vibrateOnce(14L)
                val km = getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && km != null && km.isKeyguardLocked) {
                    km.requestDismissKeyguard(this@InCallActivity, object : KeyguardManager.KeyguardDismissCallback() {
                        override fun onDismissSucceeded() {
                            privacyRevealedForCall = true
                            val cur = CallSessionBus.activeCall
                            onCallUpdated(cur, CallSessionBus.getStateOf(cur))
                        }
                    })
                } else {
                    privacyRevealedForCall = true
                    val cur = CallSessionBus.activeCall
                    onCallUpdated(cur, CallSessionBus.getStateOf(cur))
                }
            }
        }

        heroSection.addView(trustPillBox)
        heroSection.addView(preCallContextBox)
        heroSection.addView(privacyUnlockBtn)
        heroSection.addView(liveRibbonWave)

        // Clean Sensor Hint Pill sitting neatly above the controls (Matches Sources 35 & 36!)
        sensorHintBox = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14f), dp(6f), dp(14f), dp(6f))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(14f) }
            background = UnifiedGlassTokens.glassCard(palette, d, radiusDp = 16f)
        }
        sensorHintTv = TextView(this).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            setTextColor(palette.textSecondary)
            text = "Lật úp tắt tiếng  ·  Đưa lên tai bắt máy"
        }
        sensorHintBox.addView(sensorHintTv)

        // 3A. Incoming Call Controls: "Trượt để nghe >>>" + Right Coral Decline Orb + Quick Block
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
            ).apply { topMargin = dp(10f) }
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
                repo.blockNumber(rawNumber, "Chặn nhanh khi gọi đến")
                CallSessionBus.declineOrDisconnect()
            }
        }
        UnifiedGlassTokens.attachSpringPress(btnQuickBlock)
        val incomingFooterRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(10f) }
        }
        (btnQuickBlock.layoutParams as LinearLayout.LayoutParams).topMargin = 0

        val btnQuickTrust = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(dp(14f), dp(8f), dp(14f), dp(8f))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { marginEnd = dp(8f) }
            background = UnifiedGlassTokens.glassCard(palette, d, radiusDp = 16f)
            contentDescription = "Thêm số này vào danh sách tin cậy"
            addView(vecIcon(R.drawable.ic_check_circle, 14f, palette.accentEmerald).apply {
                (layoutParams as LinearLayout.LayoutParams).marginEnd = dp(6f)
            })
            addView(TextView(this@InCallActivity).apply {
                text = "Tin cậy"
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                setTextColor(palette.textPrimary)
            })
            setOnClickListener {
                vibrateOnce(20L)
                if (!currentAssessment?.normalizedNumber.isNullOrEmpty()) {
                    repo.trustNumber(rawNumber)
                    currentAssessment = null
                    Toast.makeText(this@InCallActivity, "Đã thêm vào danh sách tin cậy", Toast.LENGTH_SHORT).show()
                    visibility = View.GONE
                }
            }
        }
        UnifiedGlassTokens.attachSpringPress(btnQuickTrust)
        quickTrustBtn = btnQuickTrust

        val btnQuickSms = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(dp(14f), dp(8f), dp(14f), dp(8f))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { marginEnd = dp(8f) }
            background = UnifiedGlassTokens.glassCard(palette, d, radiusDp = 16f)
            addView(vecIcon(R.drawable.ic_sms_quick, 14f, palette.textPrimary).apply {
                (layoutParams as LinearLayout.LayoutParams).marginEnd = dp(6f)
            })
            addView(TextView(this@InCallActivity).apply {
                text = "Nhắn tin"
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                setTextColor(palette.textPrimary)
            })
            setOnClickListener {
                vibrateOnce(16L)
                showQuickRejectSmsSheet()
            }
        }
        UnifiedGlassTokens.attachSpringPress(btnQuickSms)

        incomingFooterRow.addView(btnQuickSms)
        incomingFooterRow.addView(btnQuickTrust)
        incomingFooterRow.addView(btnQuickBlock)
        incomingControlsHost.addView(incomingFooterRow)

        // 3B. Active In-Call 3x2 Glass Grid + Inline 3x4 DTMF + Wide Centered Coral "Kết thúc" Pill
        activeControlsHost = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
            visibility = View.GONE
            background = UnifiedGlassTokens.keypadSheetSurface(palette, d, 34f)
            setPadding(dp(10f), dp(14f), dp(10f), dp(10f))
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
                R.drawable.ic_call_speaker to TILE_SPEAKER,
                R.drawable.ic_call_mic_off to TILE_MUTE,
                R.drawable.ic_nav_keypad to TILE_KEYPAD,
                R.drawable.ic_record_dot to TILE_RECORD
            ),
            listOf(
                R.drawable.ic_call_note to TILE_NOTE,
                R.drawable.ic_call_volume to TILE_VOLUME,
                R.drawable.ic_call_hold to TILE_HOLD,
                R.drawable.ic_call_add to TILE_ADD
            )
        )
        tileViews.clear()

        gridSpec.forEach { rowItems ->
            val r = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    dp(80f)
                ).apply { bottomMargin = dp(11f) }
            }
            rowItems.forEachIndexed { idx, (iconRes, label) ->
                val tile = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f).apply {
                        if (idx < rowItems.lastIndex) marginEnd = dp(9f)
                    }
                    background = UnifiedGlassTokens.glassCard(palette, d, radiusDp = 18f)
                    contentDescription = label
                    setOnClickListener {
                        vibrateOnce(14L)
                        handleActiveTileClick(label)
                    }
                    if (label == TILE_SPEAKER) {
                        contentDescription = "Loa ngoài. Nhấn giữ để bật hoặc tắt tự động mở loa khi đặt máy xuống"
                        setOnLongClickListener {
                            vibrateOnce(20L)
                            val next = !prefs.gestureSmartSpeakerFlat
                            prefs.gestureSmartSpeakerFlat = next
                            Toast.makeText(
                                this@InCallActivity,
                                if (next) "Tự động mở loa khi đặt máy xuống: Bật" else "Tự động mở loa khi đặt máy xuống: Tắt",
                                Toast.LENGTH_SHORT
                            ).show()
                            true
                        }
                    }
                }
                UnifiedGlassTokens.attachSpringPress(tile)
                tile.addView(vecIcon(iconRes, 24f, palette.textPrimary))
                tile.addView(TextView(this).apply {
                    text = label
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
                    typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                    setTextColor(palette.textSecondary)
                    gravity = Gravity.CENTER
                    maxLines = 1
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    )
                    setPadding(0, dp(6f), 0, 0)
                })
                tileViews[label] = tile
                r.addView(tile)
            }
            activeGridContainer.addView(r)
        }

        inlineDtmfContainer = buildInlineDtmfKeypad(d)
        inlineDtmfContainer.visibility = View.GONE

        // FIXED & UPGRADED: Wide Centered Luminous Coral Pill "Kết thúc" (Matches Source 35!)
        val btnHangup = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(dp(156f), dp(60f)).apply { topMargin = dp(10f) }
            background = UnifiedGlassTokens.luminousActionButton(
                palette.accentCoral, palette.accentCoralDeep, d, radiusDp = 30f
            )
            elevation = dpf(8f)
            addView(vecIcon(R.drawable.ic_phone_end, 22f, Color.WHITE))
            addView(TextView(this@InCallActivity).apply {
                text = "Kết thúc"
                gravity = Gravity.CENTER
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                )
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                setTextColor(Color.WHITE)
                setPadding(0, dp(1f), 0, 0)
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

        // 1B. Multi-Call / Call Waiting Stacked Glass Banner (Visible when 2+ calls active)
        secondaryCallBanner = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12f), dp(8f), dp(10f), dp(8f))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(8f) }
            background = UnifiedGlassTokens.glassCard(palette, d, radiusDp = 16f, tintColor = palette.accentCobalt, tintStrength = 0.24f)
            visibility = View.GONE
        }
        val secCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(8f) }
        }
        secondaryCallTitleTv = TextView(this).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(palette.textPrimary)
            maxLines = 1
        }
        secondaryCallStateTv = TextView(this).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            setTextColor(palette.textSecondary)
            maxLines = 1
        }
        secCol.addView(secondaryCallTitleTv)
        secCol.addView(secondaryCallStateTv)

        btnSwapSecondary = TextView(this).apply {
            text = "Chuyển"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(palette.accentEmerald)
            setPadding(dp(10f), dp(6f), dp(10f), dp(6f))
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { marginEnd = dp(6f) }
            background = UnifiedGlassTokens.glassCard(palette, d, radiusDp = 12f, tintColor = palette.accentEmerald, tintStrength = 0.20f)
            setOnClickListener {
                vibrateOnce(14L)
                CallSessionBus.swapCalls()
            }
        }
        btnMergeSecondary = TextView(this).apply {
            text = "Gộp"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(palette.accentCobalt)
            setPadding(dp(10f), dp(6f), dp(10f), dp(6f))
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { marginEnd = dp(6f) }
            background = UnifiedGlassTokens.glassCard(palette, d, radiusDp = 12f, tintColor = palette.accentCobalt, tintStrength = 0.20f)
            setOnClickListener {
                vibrateOnce(16L)
                if (!CallSessionBus.mergeConference()) {
                    Toast.makeText(this@InCallActivity, "Nhà mạng chưa hỗ trợ gộp nhánh này.", Toast.LENGTH_SHORT).show()
                }
            }
        }
        val btnEndSec = FrameLayout(this).apply {
            contentDescription = "Kết thúc cuộc gọi thứ hai"
            layoutParams = LinearLayout.LayoutParams(dp(30f), dp(30f))
            background = UnifiedGlassTokens.luminousActionButton(palette.accentCoral, palette.accentCoralDeep, d, radiusDp = 15f)
            addView(vecIcon(R.drawable.ic_phone_end, 14f, Color.WHITE), FrameLayout.LayoutParams(dp(14f), dp(14f), Gravity.CENTER))
            setOnClickListener {
                vibrateOnce(18L)
                CallSessionBus.declineOrDisconnect(CallSessionBus.getSecondaryCall())
            }
        }
        secondaryCallBanner.addView(secCol)
        secondaryCallBanner.addView(btnSwapSecondary)
        secondaryCallBanner.addView(btnMergeSecondary)
        secondaryCallBanner.addView(btnEndSec)

        shellCol.addView(topHeaderBar)
        shellCol.addView(secondaryCallBanner)
        shellCol.addView(heroSection)
        driveBannerBox = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14f), dp(7f), dp(14f), dp(7f))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(8f) }
            background = UnifiedGlassTokens.glassCard(palette, d, radiusDp = 16f, tintColor = palette.accentCobalt, tintStrength = 0.34f)
            visibility = View.GONE
            setOnClickListener {
                timerHandler.removeCallbacks(driveAutoAnswerRunnable)
                visibility = View.GONE
                Toast.makeText(this@InCallActivity, "Đã hủy tự động nghe máy", Toast.LENGTH_SHORT).show()
            }
        }
        driveBannerBox.addView(vecIcon(R.drawable.ic_drive_car, 14f, Color.WHITE).apply {
            (layoutParams as LinearLayout.LayoutParams).marginEnd = dp(6f)
        })
        driveBannerTv = TextView(this).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(Color.WHITE)
        }
        driveBannerBox.addView(driveBannerTv)

        shellCol.addView(driveBannerBox)
        shellCol.addView(sensorHintBox)
        shellCol.addView(incomingControlsHost)
        shellCol.addView(activeControlsHost)
        posterBgView = ImageView(this).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            scaleX = 1.08f
            scaleY = 1.08f
            visibility = View.GONE
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        }
        posterVeilView = View(this).apply {
            setBackgroundColor(Color.argb(if (palette.isDark) 152 else 118, 10, 18, 26))
            visibility = View.GONE
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        }
        rootFrame.addView(posterBgView)
        rootFrame.addView(posterVeilView)
        rootFrame.addView(shellCol)

        ViewCompat.setOnApplyWindowInsetsListener(rootFrame) { _, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            shellCol.setPadding(dp(18f), bars.top + dp(6f), dp(18f), bars.bottom + dp(18f))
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
            setTextColor(palette.accentEmerald)
            setPadding(dp(12f), dp(6f), dp(12f), dp(6f))
            background = UnifiedGlassTokens.glassCard(palette, d, radiusDp = 14f)
            setOnClickListener {
                vibrateOnce(12L)
                toggleDtmfSmooth(false)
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
                    dp(50f)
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

    private fun toggleDtmfSmooth(showDtmf: Boolean) {
        isDtmfOpen = showDtmf
        if (showDtmf) {
            activeGridContainer.visibility = View.GONE
            UnifiedGlassTokens.springRevealView(inlineDtmfContainer, slideFromY = dp(18f).toFloat(), startScale = 0.96f)
        } else {
            inlineDtmfContainer.visibility = View.GONE
            UnifiedGlassTokens.springRevealView(activeGridContainer, slideFromY = dp(18f).toFloat(), startScale = 0.96f)
        }
    }

    private fun setTile(name: String, active: Boolean, caption: String, accent: Int = palette.accentEmerald) {
        val tile = tileViews[name] ?: return
        val captionTv = tile.getChildAt(1) as? TextView
        val key = "$active|$accent"
        if (captionTv?.text?.toString() != caption) captionTv?.text = caption
        if (tile.tag == key) return
        tile.tag = key
        tile.background = UnifiedGlassTokens.glassCard(
            palette, resources.displayMetrics.density, radiusDp = 18f,
            tintColor = if (active) accent else null,
            tintStrength = 0.26f
        )
        tile.isSelected = active
    }

    /** Vẽ lại các ô theo trạng thái thật của hệ thống, không dựa vào lần bấm trước. */
    private fun refreshTiles() {
        if (tileViews.isEmpty()) return
        val route = CallSessionBus.audioRoute
        val speakerCaption = when (route) {
            CallAudioState.ROUTE_SPEAKER -> "Loa đang bật"
            CallAudioState.ROUTE_BLUETOOTH -> "Bluetooth"
            CallAudioState.ROUTE_WIRED_HEADSET -> "Tai nghe"
            else -> TILE_SPEAKER
        }
        val onSpeaker = route == CallAudioState.ROUTE_SPEAKER || route == CallAudioState.ROUTE_BLUETOOTH
        setTile(TILE_SPEAKER, onSpeaker, speakerCaption)
        val muted = CallSessionBus.isMuted
        setTile(TILE_MUTE, muted, if (muted) "Mic đang tắt" else TILE_MUTE)
        val held = CallSessionBus.getStateOf(CallSessionBus.activeCall) == Call.STATE_HOLDING
        setTile(TILE_HOLD, held, if (held) "Đang giữ" else TILE_HOLD)
        updateRecordTile()
    }

    private fun updateRecordTile() {
        val recording = CallRecorder.isRecording
        val since = CallRecorder.recordingSinceMs
        val caption = when {
            !recording -> TILE_RECORD
            since == 0L -> "Đang bật…"
            else -> "● " + formatCallDuration(System.currentTimeMillis() - since)
        }
        setTile(TILE_RECORD, recording, caption, palette.accentCoral)
    }

    private fun handleActiveTileClick(label: String) {
        when (label) {
            TILE_SPEAKER -> {
                if (CallSessionBus.isBluetoothAvailable) {
                    showAudioRouteSheet()
                } else {
                    CallSessionBus.setSpeakerphone(!CallSessionBus.isSpeakerOn)
                }
            }
            TILE_MUTE -> CallSessionBus.setMuted(!CallSessionBus.isMuted)
            TILE_HOLD -> {
                val held = CallSessionBus.getStateOf(CallSessionBus.activeCall) == Call.STATE_HOLDING
                if (!CallSessionBus.toggleHold(!held)) {
                    Toast.makeText(this, "Nhà mạng không cho giữ máy lúc này", Toast.LENGTH_SHORT).show()
                }
            }
            TILE_VOLUME -> {
                val am = getSystemService(Context.AUDIO_SERVICE) as? AudioManager
                if (am != null) LiquidGlassBottomSheet.showCallVolume(this, palette, am)
            }
            TILE_KEYPAD -> toggleDtmfSmooth(!isDtmfOpen)
            TILE_RECORD -> toggleRecording()
            TILE_ADD -> openAddCall()
            TILE_NOTE -> {
                val norm = currentAssessment?.normalizedNumber.orEmpty()
                if (norm.isEmpty()) {
                    Toast.makeText(this, "Không có số để lưu ghi chú", Toast.LENGTH_SHORT).show()
                    return
                }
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

    private fun showAudioRouteSheet() {
        val current = CallSessionBus.audioRoute
        fun row(route: Int, icon: Int, title: String) = LiquidGlassBottomSheet.ActionRow(
            iconRes = icon,
            title = if (route == current) "$title · đang dùng" else title,
            accentColor = if (route == current) palette.accentEmerald else null
        ) { CallSessionBus.setAudioRoute(route) }
        LiquidGlassBottomSheet.showActions(
            context = this,
            palette = palette,
            title = "Nghe bằng",
            actions = listOf(
                row(CallAudioState.ROUTE_BLUETOOTH, R.drawable.ic_headset_voice, "Thiết bị Bluetooth"),
                row(CallAudioState.ROUTE_SPEAKER, R.drawable.ic_call_speaker, "Loa ngoài"),
                row(CallAudioState.ROUTE_WIRED_OR_EARPIECE, R.drawable.ic_phone_outline, "Loa trong / tai nghe dây")
            )
        )
    }

    /** Mở bàn phím để gọi thêm người; hệ thống tự giữ máy cuộc hiện tại khi cuộc mới bắt đầu. */
    private fun openAddCall() {
        if (CallSessionBus.getSecondaryCall() != null) {
            Toast.makeText(this, "Đang có hai cuộc gọi. Hãy gộp hoặc kết thúc một cuộc trước.", Toast.LENGTH_LONG).show()
            return
        }
        try {
            startActivity(
                Intent(this, MainDialerActivity::class.java)
                    .setAction(MainDialerActivity.ACTION_OPEN_KEYPAD)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            )
        } catch (_: Throwable) {
        }
    }

    // ---- ghi âm -----------------------------------------------------------------------------

    private fun toggleRecording() {
        if (CallRecorder.isRecording) {
            CallRecorder.stop()
            return
        }
        if (CallSessionBus.getStateOf(CallSessionBus.activeCall) != Call.STATE_ACTIVE) {
            Toast.makeText(this, "Chỉ ghi âm được khi hai bên đang nói chuyện", Toast.LENGTH_SHORT).show()
            return
        }
        if (prefs.recordConsentShown) {
            startRecordingOrSetup()
        } else {
            RecordingUi.showConsent(this, palette) {
                prefs.recordConsentShown = true
                startRecordingOrSetup()
            }
        }
    }

    private fun startRecordingOrSetup() {
        if (CallRecorder.readiness(this) == CallRecorder.Readiness.NEEDS_SETUP) {
            RecordingUi.showSetup(this, palette)
            return
        }
        CallSessionBus.inCallService?.let { CallRecorder.startManually(it) }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        // Còn thiếu bước khác thì tấm hướng dẫn vẫn đang mở, không mở chồng thêm.
        if (requestCode == RecordingUi.REQUEST_MIC &&
            CallRecorder.readiness(this) != CallRecorder.Readiness.NEEDS_SETUP
        ) {
            startRecordingOrSetup()
        }
    }

    override fun onRecordingChanged() {
        runOnUiThread { updateRecordTile() }
    }

    override fun onAudioStateChanged() {
        runOnUiThread { refreshTiles() }
    }

    override fun onPostDialWait(call: Call, remaining: String) {
        runOnUiThread {
            if (isFinishing || isDestroyed) return@runOnUiThread
            LiquidGlassBottomSheet.showActions(
                context = this,
                palette = palette,
                title = "Gửi tiếp các số này?",
                subtitle = remaining,
                actions = listOf(
                    LiquidGlassBottomSheet.ActionRow(R.drawable.ic_nav_keypad, "Gửi", palette.accentEmerald) {
                        call.postDialContinue(true)
                    },
                    LiquidGlassBottomSheet.ActionRow(R.drawable.ic_backspace, "Không gửi") {
                        call.postDialContinue(false)
                    }
                )
            )
        }
    }

    // ---- chọn SIM và cuộc gọi nhóm ----------------------------------------------------------

    /** Hệ thống chưa biết gọi bằng SIM nào: hỏi người dùng, nếu không cuộc gọi sẽ đứng yên. */
    private fun showSimPicker(call: Call) {
        if (simPickerShownFor === call) return
        simPickerShownFor = call
        val accounts = repo.getSimPhoneAccounts()
        if (accounts.isEmpty()) {
            call.disconnect()
            Toast.makeText(this, "Không tìm thấy SIM để gọi", Toast.LENGTH_LONG).show()
            return
        }
        LiquidGlassBottomSheet.showActions(
            context = this,
            palette = palette,
            title = "Gọi bằng SIM nào?",
            subtitle = currentAssessment?.displayNumber,
            actions = accounts.mapIndexed { index, handle ->
                LiquidGlassBottomSheet.ActionRow(
                    iconRes = R.drawable.ic_sim_card,
                    title = "SIM ${index + 1}",
                    accentColor = if (index == 0) palette.accentEmerald else palette.accentCobalt
                ) { call.phoneAccountSelected(handle, false) }
            }
        )
    }

    private fun nameOf(call: Call): String {
        val raw = DialCodes.withoutPostDial(call.details?.handle?.schemeSpecificPart.orEmpty())
        if (raw.isBlank()) return "Số ẩn"
        return secondaryNames.getOrPut(raw) {
            repo.findContactNameByNumber(raw) ?: VietnamesePhoneClassifier.formatDisplayNumber(raw)
        }
    }

    private fun showConferenceMembers() {
        val conference = CallSessionBus.activeCall ?: return
        val members = conference.children
        if (members.isEmpty()) return
        val actions = members.flatMap { member ->
            val name = nameOf(member)
            val rows = ArrayList<LiquidGlassBottomSheet.ActionRow>()
            if (member.details?.can(Call.Details.CAPABILITY_SEPARATE_FROM_CONFERENCE) == true) {
                rows.add(
                    LiquidGlassBottomSheet.ActionRow(R.drawable.ic_swap_calls, "Nói riêng với $name", palette.accentCobalt) {
                        member.splitFromConference()
                    }
                )
            }
            if (member.details?.can(Call.Details.CAPABILITY_DISCONNECT_FROM_CONFERENCE) != false) {
                rows.add(
                    LiquidGlassBottomSheet.ActionRow(R.drawable.ic_phone_end, "Ngắt $name", palette.accentCoral) {
                        member.disconnect()
                    }
                )
            }
            rows
        }
        LiquidGlassBottomSheet.showActions(this, palette, "Cuộc gọi nhóm (${members.size})", null, actions)
    }

    // ---- kết thúc ---------------------------------------------------------------------------

    /** Báo ngắn lý do rồi mới đóng, để người dùng biết máy bận, không liên lạc được hay đã nói bao lâu. */
    private fun showEndedThenFinish() {
        waveLeft.stopAnimating()
        waveRight.stopAnimating()
        medallionView.stopPulse()
        liveRibbonWave.stopAnimating()
        timerHandler.removeCallbacks(driveAutoAnswerRunnable)
        timerHandler.removeCallbacks(timerRunnable)
        vipFlash.stop()
        gestureEngine.stop()
        gestureMode = ""
        if (endingShown) return
        endingShown = true
        if (lastUiMode == 0) {
            finish()
            return
        }
        topCapsuleTv.text = CallSessionBus.lastEndSummary ?: "Đã kết thúc"
        topCapsuleIcon.visibility = View.GONE
        waveLeft.visibility = View.GONE
        waveRight.visibility = View.GONE
        liveRibbonWave.visibility = View.INVISIBLE
        listOf(activeControlsHost, incomingControlsHost).forEach { it.alpha = 0.35f }
        timerHandler.postDelayed(finishAfterEnd, END_NOTICE_MS)
    }

    private fun cancelEnding() {
        if (!endingShown) return
        endingShown = false
        timerHandler.removeCallbacks(finishAfterEnd)
        listOf(activeControlsHost, incomingControlsHost).forEach { it.alpha = 1f }
        medallionView.startPulse()
        // Cuộc gọi mới bắt đầu sạch: bàn phím đóng, số đã bấm và quyền xem tên của cuộc cũ được bỏ.
        lastUiMode = 0
        privacyRevealedForCall = false
        dtmfHistory.clear()
        dtmfTypedTv.text = "Bàn phím tổng đài"
        isDtmfOpen = false
        inlineDtmfContainer.visibility = View.GONE
        activeGridContainer.visibility = View.VISIBLE
    }

    override fun onCallUpdated(call: Call?, state: Int) {
        runOnUiThread {
            if (call == null || state == Call.STATE_DISCONNECTED) {
                showEndedThenFinish()
                return@runOnUiThread
            }
            cancelEnding()
            val newNumber = DialCodes.withoutPostDial(call.details?.handle?.schemeSpecificPart ?: "")
            val numberChanged = newNumber != rawNumber
            rawNumber = newNumber
            val assessment = currentAssessment?.takeIf { !numberChanged }
                ?: CallSessionBus.screenedAssessmentFor(rawNumber)
                ?: repo.evaluateNumber(rawNumber)
            currentAssessment = assessment
            if (state == Call.STATE_SELECT_PHONE_ACCOUNT) showSimPicker(call)

            // Refresh Secondary / Call Waiting Banner when 2+ calls are active
            val secCall = CallSessionBus.getSecondaryCall()
            if (secCall != null) {
                val secSt = CallSessionBus.getStateOf(secCall)
                secondaryCallTitleTv.text = if (CallSessionBus.isConference(secCall)) {
                    "Cuộc gọi nhóm (${secCall.children.size})"
                } else {
                    nameOf(secCall)
                }
                btnSwapSecondary.text = if (secSt == Call.STATE_RINGING) "Nghe" else "Chuyển"
                secondaryCallStateTv.text = when (secSt) {
                    Call.STATE_RINGING -> "Đang gọi đến · nghe sẽ giữ máy cuộc hiện tại"
                    Call.STATE_HOLDING -> "Đang giữ máy"
                    else -> "Đang hoạt động"
                }
                btnMergeSecondary.visibility = if (CallSessionBus.canMergeConference()) View.VISIBLE else View.GONE
                secondaryCallBanner.visibility = View.VISIBLE
            } else {
                secondaryCallBanner.visibility = View.GONE
            }

            // Check Lock-Screen Privacy Mask (hide identity on locked screen until unlocked!)
            val km = getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
            val maskPrivateIdentity = prefs.lockScreenPrivacyMask &&
                !privacyRevealedForCall &&
                state == Call.STATE_RINGING &&
                (km?.isKeyguardLocked == true)

            // Load Pre-Call Context Card asynchronously (Call Note + Last Contact History)
            if (maskPrivateIdentity) {
                preCallContextBox.visibility = View.GONE
            } else if (assessment.normalizedNumber.isNotEmpty() && assessment.normalizedNumber != lastLoadedContextNorm) {
                lastLoadedContextNorm = assessment.normalizedNumber
                val targetNum = rawNumber
                preCallContextBox.visibility = View.GONE
                bgContextExecutor.execute {
                    val summary = repo.buildPreCallContextSummary(targetNum)
                    runOnUiThread {
                        if (!isFinishing && !isDestroyed && targetNum == rawNumber && !summary.isNullOrBlank()) {
                            preCallContextTv.text = summary
                            preCallContextBox.visibility = View.VISIBLE
                        }
                    }
                }
            }

            // Load per-contact full-screen Liquid Glass Contact Poster if configured
            if (assessment.normalizedNumber.isNotEmpty() && assessment.normalizedNumber != lastLoadedPosterNorm) {
                lastLoadedPosterNorm = assessment.normalizedNumber
                val bmp = ContactPosterStore.loadPosterBitmap(this, assessment.normalizedNumber)
                if (bmp != null) {
                    posterBgView.setImageBitmap(bmp)
                    posterBgView.visibility = View.VISIBLE
                    posterVeilView.visibility = View.VISIBLE
                } else {
                    posterBgView.visibility = View.GONE
                    posterVeilView.visibility = View.GONE
                }
            }

            val d = resources.displayMetrics.density
            val accent = UnifiedGlassTokens.trustAccentColor(assessment.trustLevel, palette)

            // Only rebuild SilkAurora backdrop if trust level actually changed (Zero wasted redraws!)
            if (lastAppliedTrustLevel != assessment.trustLevel) {
                lastAppliedTrustLevel = assessment.trustLevel
                rootFrame.background = UnifiedGlassTokens.screenBackdrop(palette, accent)
                val shieldIconRes = when (assessment.trustLevel) {
                    CallerTrustLevel.SCAM_BLOCKED -> R.drawable.ic_status_blocked
                    CallerTrustLevel.SUSPICIOUS_ANNOY -> R.drawable.ic_status_warning
                    else -> R.drawable.ic_shield_check
                }
                medallionView.configure(accent, shieldIconRes)
                liveRibbonWave.setAccentColor(accent)
                waveLeft.setWaveColor(accent)
                waveRight.setWaveColor(accent)
            }

            // Title, Subtitle & Trust Badge Pill
            tvCallerTitle.text = assessment.titleText
            if (assessment.trustLevel == CallerTrustLevel.CONTACT) {
                tvCallerSubtitle.text = if (assessment.contactName != null) {
                    "${assessment.displayNumber} · ${assessment.carrierName} · Danh bạ"
                } else {
                    "${assessment.categoryLabel} · ${assessment.carrierName}"
                }
                titleBadgeIcon.visibility = View.VISIBLE
                titleBadgeIcon.setImageResource(R.drawable.ic_verified_seal)
                titleBadgeIcon.setColorFilter(accent)
                trustPillTv.text = "ĐÃ XÁC MINH · DANH BẠ"
                trustPillIcon.setImageResource(R.drawable.ic_status_verified)
            } else if (assessment.trustLevel == CallerTrustLevel.VERIFIED_UTILITY) {
                tvCallerSubtitle.text = "${assessment.displayNumber} · ${assessment.carrierName} · Đã xác minh"
                titleBadgeIcon.visibility = View.VISIBLE
                titleBadgeIcon.setImageResource(R.drawable.ic_verified_seal)
                titleBadgeIcon.setColorFilter(accent)
                trustPillTv.text = "ĐÃ XÁC MINH · AN TOÀN"
                trustPillIcon.setImageResource(R.drawable.ic_status_verified)
            } else if (assessment.trustLevel == CallerTrustLevel.SUSPICIOUS_ANNOY) {
                tvCallerSubtitle.text = assessment.detailSubtitle
                titleBadgeIcon.visibility = View.VISIBLE
                titleBadgeIcon.setImageResource(R.drawable.ic_status_warning)
                titleBadgeIcon.setColorFilter(accent)
                trustPillTv.text = "NGHI NGỜ · RỦI RO ${assessment.riskScore}/100"
                trustPillIcon.setImageResource(R.drawable.ic_status_warning)
            } else if (assessment.trustLevel == CallerTrustLevel.SCAM_BLOCKED) {
                tvCallerSubtitle.text = assessment.detailSubtitle
                titleBadgeIcon.visibility = View.VISIBLE
                titleBadgeIcon.setImageResource(R.drawable.ic_status_blocked)
                titleBadgeIcon.setColorFilter(accent)
                trustPillTv.text = "LỪA ĐẢO / SPAM · RỦI RO ${assessment.riskScore}/100"
                trustPillIcon.setImageResource(R.drawable.ic_status_blocked)
            } else {
                tvCallerSubtitle.text = assessment.detailSubtitle
                titleBadgeIcon.visibility = View.GONE
                trustPillTv.text = "SỐ NGOÀI DANH BẠ"
                trustPillIcon.setImageResource(R.drawable.ic_nav_shield)
            }
            trustPillTv.setTextColor(accent)
            trustPillIcon.setColorFilter(accent)
            val conference = CallSessionBus.isConference(call)
            if (conference) {
                tvCallerTitle.text = "Cuộc gọi nhóm (${call.children.size})"
                tvCallerSubtitle.text = "Chạm vào tên để tách hoặc ngắt từng người"
                titleBadgeIcon.visibility = View.GONE
            }
            tvCallerTitle.setOnClickListener(if (conference) View.OnClickListener { showConferenceMembers() } else null)
            tvCallerTitle.isClickable = conference
            // Đã có dấu tích cạnh tên và dòng phụ nên số an toàn không cần thêm viên nhãn lặp lại.
            maskCallerPhoto = false
            updateCallerAvatar(if (conference) "" else assessment.normalizedNumber)
            trustPillBox.visibility = if (conference || assessment.trustLevel == CallerTrustLevel.CONTACT ||
                assessment.trustLevel == CallerTrustLevel.VERIFIED_UTILITY) View.GONE else View.VISIBLE
            quickTrustBtn?.visibility = if (assessment.trustLevel == CallerTrustLevel.CONTACT ||
                assessment.trustLevel == CallerTrustLevel.VERIFIED_UTILITY ||
                prefs.isVipNumber(assessment.normalizedNumber)) View.GONE else View.VISIBLE
            trustPillBox.background = UnifiedGlassTokens.glassCard(palette, d, radiusDp = 14f, tintColor = accent, tintStrength = 0.24f)

            if (maskPrivateIdentity) {
                posterBgView.visibility = View.GONE
                posterVeilView.visibility = View.GONE
                lastLoadedPosterNorm = "" // mở khóa xong thì nạp lại ảnh nền
                tvCallerTitle.text = "Cuộc gọi đến"
                tvCallerSubtitle.text = "Chế độ Riêng tư Màn hình khóa"
                titleBadgeIcon.visibility = View.GONE
                trustPillTv.text = "ĐÃ ẨN THÔNG TIN"
                trustPillBox.visibility = View.VISIBLE
                maskCallerPhoto = true
                photoLookupNumber = null
                callerAvatar?.visibility = View.GONE
                trustPillIcon.setImageResource(R.drawable.ic_lock_privacy)
                privacyUnlockBtn.visibility = View.VISIBLE
            } else {
                privacyUnlockBtn.visibility = View.GONE
            }

            val targetMode = if (state == Call.STATE_RINGING) 1 else 2
            val modeChanged = (targetMode != lastUiMode)
            lastUiMode = targetMode

            // Giữ sáng khi đổ chuông hoặc đang gọi đi; lúc nói chuyện thì để máy tự tắt màn hình.
            if (state == Call.STATE_ACTIVE || state == Call.STATE_HOLDING) {
                window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            } else {
                window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            }
            refreshTiles()

            if (targetMode == 1) {
                volumeControlStream = AudioManager.STREAM_RING
                if (modeChanged) {
                    activeControlsHost.visibility = View.GONE
                    UnifiedGlassTokens.springRevealView(incomingControlsHost, slideFromY = dp(24f).toFloat(), startScale = 0.96f)
                } else {
                    incomingControlsHost.visibility = View.VISIBLE
                    activeControlsHost.visibility = View.GONE
                }
                liveRibbonWave.visibility = View.INVISIBLE
                liveRibbonWave.stopAnimating()

                topCapsuleIcon.visibility = View.VISIBLE
                waveLeft.visibility = View.GONE
                waveRight.visibility = View.GONE
                waveLeft.stopAnimating()
                waveRight.stopAnimating()

                topCapsuleTv.text = when {
                    maskPrivateIdentity -> "Đã ẩn thông tin"
                    assessment.contactName != null -> "Cuộc gọi đến"
                    else -> assessment.categoryLabel
                }
                topCapsuleIcon.setColorFilter(accent)
                topCapsuleBox.background = UnifiedGlassTokens.glassCard(
                    palette, d, radiusDp = 17f, tintColor = accent, tintStrength = 0.26f, isCapsuleDock = true
                )

                val allowRaiseAnswer = prefs.gestureRaiseToAnswer &&
                    assessment.trustLevel != CallerTrustLevel.SCAM_BLOCKED &&
                    assessment.trustLevel != CallerTrustLevel.SUSPICIOUS_ANNOY

                if (modeChanged || numberChanged) {
                    val hints = listOfNotNull(
                        "Lật úp tắt tiếng".takeIf { prefs.gestureFlipToSilence },
                        "Đưa lên tai bắt máy".takeIf { allowRaiseAnswer }
                    )
                    sensorHintTv.text = hints.joinToString("  ·  ")
                    sensorHintBox.visibility = if (hints.isEmpty()) View.GONE else View.VISIBLE
                }

                // Smart VIP LED Flash (ONLY for Contact / Verified calls in Silent/Vibrate mode)
                if (prefs.vipFlashOnSilent &&
                    (assessment.trustLevel == CallerTrustLevel.CONTACT ||
                        assessment.trustLevel == CallerTrustLevel.VERIFIED_UTILITY)
                ) {
                    vipFlash.startIfSilentMode()
                } else {
                    vipFlash.stop()
                }

                // Hands-Free Drive Mode: 4s auto-answer for Contacts when Bluetooth/Headset connected
                // Chỉ bắt đầu đếm một lần cho mỗi cuộc gọi, không đếm lại mỗi khi có cập nhật.
                if (modeChanged || numberChanged) {
                    timerHandler.removeCallbacks(driveAutoAnswerRunnable)
                    val btConnected = CallerVoiceAnnouncer.isHeadsetOrBluetoothConnected(this)
                    if (prefs.handsFreeDriveMode && btConnected &&
                        assessment.trustLevel == CallerTrustLevel.CONTACT
                    ) {
                        driveCountdownSec = 4
                        driveBannerBox.visibility = View.VISIBLE
                        timerHandler.post(driveAutoAnswerRunnable)
                    } else {
                        driveBannerBox.visibility = View.GONE
                    }
                }

                startGesturesOnce("ring:$rawNumber:$allowRaiseAnswer") { gestureEngine.startForIncomingCall(
                    SmartCallGestureEngine.Config(
                        flipToSilence = prefs.gestureFlipToSilence,
                        raiseToAnswer = allowRaiseAnswer,
                        pickupReduceRing = prefs.gesturePickupReduceRing,
                        smartSpeakerFlat = prefs.gestureSmartSpeakerFlat,
                        shakeToDecline = prefs.gestureShakeToDecline,
                        pocketGuard = prefs.gesturePocketGuard
                    )
                ) }
            } else {
                volumeControlStream = AudioManager.STREAM_VOICE_CALL
                restoreRingVolumeIfReduced()

                // Stop VIP Flash & Drive countdown as soon as call connects
                vipFlash.stop()
                timerHandler.removeCallbacks(driveAutoAnswerRunnable)
                driveBannerBox.visibility = View.GONE

                // Smooth 120Hz Liquid Morphing Transition into Active Call Mode!
                if (modeChanged) {
                    incomingControlsHost.visibility = View.GONE
                    UnifiedGlassTokens.springRevealView(activeControlsHost, slideFromY = dp(28f).toFloat(), startScale = 0.95f)
                    UnifiedGlassTokens.springRevealView(liveRibbonWave, startScale = 0.92f)
                    // Elastic scale pulse on Shield Medallion
                    UnifiedGlassTokens.springTo(medallionView, DynamicAnimation.SCALE_X, 0.92f, 260f, 0.80f)
                    UnifiedGlassTokens.springTo(medallionView, DynamicAnimation.SCALE_Y, 0.92f, 260f, 0.80f)
                } else {
                    incomingControlsHost.visibility = View.GONE
                    activeControlsHost.visibility = View.VISIBLE
                    liveRibbonWave.visibility = View.VISIBLE
                }
                liveRibbonWave.startAnimating()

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
                        Call.STATE_SELECT_PHONE_ACCOUNT -> "Chọn SIM để gọi"
                        Call.STATE_DISCONNECTING -> "Đang kết thúc..."
                        else -> "Đang kết nối..."
                    }
                }

                sensorHintBox.visibility = View.GONE

                // Loa thông minh chỉ có nghĩa khi đã có người nghe máy.
                if (state == Call.STATE_ACTIVE && prefs.gestureSmartSpeakerFlat) {
                    startGesturesOnce("active:$rawNumber") {
                        gestureEngine.startForActiveCall(SmartCallGestureEngine.Config(smartSpeakerFlat = true))
                    }
                } else {
                    gestureEngine.stop()
                    gestureMode = ""
                }
            }
        }
    }

    /** Cảm biến chỉ khởi động lại khi đổi chế độ; khởi động lại liên tục làm cử chỉ không nhận. */
    private inline fun startGesturesOnce(mode: String, start: () -> Unit) {
        if (gestureMode == mode) return
        gestureMode = mode
        start()
    }

    override fun onCallEnded(rawNumber: String, durationMs: Long, wasIncoming: Boolean) {
        runOnUiThread { if (CallSessionBus.activeCall == null) showEndedThenFinish() }
    }

    @SuppressLint("MissingPermission")
    override fun onFlipToSilence() {
        CallerVoiceAnnouncer.stop()
        vipFlash.stop()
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
                if (cur > 2) {
                    if (savedRingVolumeBeforePickup == null) savedRingVolumeBeforePickup = cur
                    am?.setStreamVolume(AudioManager.STREAM_RING, 2, 0)
                }
            } catch (_: Throwable) {
            }
        }
    }

    private fun restoreRingVolumeIfReduced() {
        val original = savedRingVolumeBeforePickup ?: return
        savedRingVolumeBeforePickup = null
        try {
            val am = getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            am?.setStreamVolume(AudioManager.STREAM_RING, original, 0)
        } catch (_: Throwable) {
        }
    }

    override fun onSmartSpeakerChanged(enableSpeaker: Boolean) {
        runOnUiThread {
            // Đang dùng tai nghe thì không giật tiếng sang loa.
            if (CallSessionBus.isHeadsetAvailable || CallSessionBus.isSpeakerOn == enableSpeaker) return@runOnUiThread
            CallSessionBus.setSpeakerphone(enableSpeaker)
        }
    }

    override fun onShakeToDecline() {
        runOnUiThread {
            vibrateOnce(30L)
            if (prefs.shakeDeclineAutoSms && rawNumber.isNotEmpty()) {
                CallSessionBus.rejectWithSmsMessage("Tôi đang bận, sẽ gọi lại cho bạn sau nhé.")
            } else {
                CallSessionBus.declineOrDisconnect()
            }
        }
    }

    override fun onPocketStateChanged(inPocket: Boolean) {
        runOnUiThread {
            sliderView.isLockedInPocket = inPocket
            if (inPocket) {
                sensorHintTv.text = "Đang trong túi quần · Khóa chạm nhầm"
                sensorHintBox.visibility = View.VISIBLE
            }
        }
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        val state = CallSessionBus.getStateOf(CallSessionBus.activeCall)
        if (keyCode == KeyEvent.KEYCODE_VOLUME_DOWN || keyCode == KeyEvent.KEYCODE_VOLUME_UP) {
            if (state == Call.STATE_RINGING) {
                if (prefs.gestureHardwareKeyQuickSilence) {
                    if (event == null || event.repeatCount == 0) {
                        onFlipToSilence()
                    }
                    return true
                }
                return super.onKeyDown(keyCode, event)
            }
            // Active / Dialing / Connecting / Holding -> Adjust Call Voice Volume (supports Bluetooth SCO + System UI)
            val direction = if (keyCode == KeyEvent.KEYCODE_VOLUME_UP) {
                AudioManager.ADJUST_RAISE
            } else {
                AudioManager.ADJUST_LOWER
            }
            return try {
                val am = getSystemService(Context.AUDIO_SERVICE) as? AudioManager
                if (am != null) {
                    adjustCallVolume(am, direction)
                    true
                } else {
                    super.onKeyDown(keyCode, event)
                }
            } catch (_: Throwable) {
                super.onKeyDown(keyCode, event)
            }
        }

        if (keyCode == KeyEvent.KEYCODE_POWER &&
            state == Call.STATE_RINGING &&
            prefs.gestureHardwareKeyQuickSilence
        ) {
            val now = System.currentTimeMillis()
            if (now - lastPowerPressMs < 650L) {
                CallSessionBus.declineOrDisconnect()
                return true
            }
            lastPowerPressMs = now
        }
        return super.onKeyDown(keyCode, event)
    }

    /** Ảnh danh bạ của người gọi; không có ảnh thì hiện chữ cái đầu của tên. */
    private fun updateCallerAvatar(number: String) {
        if (number.isEmpty()) {
            photoLookupNumber = null
            callerAvatar?.visibility = View.GONE
            return
        }
        if (number == photoLookupNumber) return
        photoLookupNumber = number
        callerAvatar?.visibility = View.GONE
        Thread {
            var name: String? = null
            var photo: android.graphics.Bitmap? = null
            try {
                val lookup = android.net.Uri.withAppendedPath(
                    android.provider.ContactsContract.PhoneLookup.CONTENT_FILTER_URI,
                    android.net.Uri.encode(number)
                )
                var photoUri: String? = null
                contentResolver.query(
                    lookup,
                    arrayOf(
                        android.provider.ContactsContract.PhoneLookup.DISPLAY_NAME,
                        android.provider.ContactsContract.PhoneLookup.PHOTO_URI
                    ),
                    null, null, null
                )?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        name = cursor.getString(0)
                        photoUri = cursor.getString(1)
                    }
                }
                val uri = photoUri
                if (uri != null) {
                    contentResolver.openInputStream(android.net.Uri.parse(uri))?.use { stream ->
                        photo = android.graphics.BitmapFactory.decodeStream(stream)
                    }
                }
            } catch (_: Throwable) {
            }
            val contactName = name ?: return@Thread
            val bitmap = photo
            runOnUiThread {
                if (photoLookupNumber != number || maskCallerPhoto) return@runOnUiThread
                val avatarView = callerAvatar ?: return@runOnUiThread
                if (bitmap != null) {
                    avatarView.text = ""
                    avatarView.background = CircleBitmapDrawable(bitmap)
                } else {
                    avatarView.text = contactName.trim().firstOrNull()?.uppercase() ?: "?"
                    avatarView.background = UnifiedGlassTokens.glassCard(
                        palette, resources.displayMetrics.density, radiusDp = 48f,
                        tintColor = palette.accentEmerald, tintStrength = 0.7f
                    )
                }
                avatarView.visibility = View.VISIBLE
            }
        }.start()
    }

    /** Chỉnh âm lượng cuộc gọi; nếu hệ thống không đổi thì tự đặt giá trị kế tiếp. */
    private fun adjustCallVolume(am: AudioManager, direction: Int) {
        val stream = AudioManager.STREAM_VOICE_CALL
        val before = am.getStreamVolume(stream)
        am.adjustStreamVolume(stream, direction, AudioManager.FLAG_SHOW_UI)
        val after = am.getStreamVolume(stream)
        if (after == before) {
            val step = if (direction == AudioManager.ADJUST_RAISE) 1 else -1
            val target = (before + step).coerceIn(am.getStreamMinVolume(stream), am.getStreamMaxVolume(stream))
            if (target != before) am.setStreamVolume(stream, target, AudioManager.FLAG_SHOW_UI)
        }
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent?): Boolean {
        if (keyCode == KeyEvent.KEYCODE_VOLUME_DOWN || keyCode == KeyEvent.KEYCODE_VOLUME_UP) {
            val state = CallSessionBus.getStateOf(CallSessionBus.activeCall)
            if (state != Call.STATE_RINGING || prefs.gestureHardwareKeyQuickSilence) {
                return true
            }
        }
        return super.onKeyUp(keyCode, event)
    }

    private fun showQuickRejectSmsSheet() {
        val quickReplies = listOf(
            "Tôi đang lái xe, sẽ gọi lại cho bạn sau nhé.",
            "Tôi đang bận họp, vui lòng nhắn tin hoặc Zalo giúp tôi.",
            "Nhờ bạn gửi hàng tại lễ tân / bảo vệ giúp mình nhé."
        )
        val actions = quickReplies.map { msg ->
            LiquidGlassBottomSheet.ActionRow(
                iconRes = R.drawable.ic_sms_quick,
                title = msg,
                accentColor = palette.accentCobalt
            ) {
                rejectIncomingWithSms(msg)
            }
        } + listOf(
            LiquidGlassBottomSheet.ActionRow(
                iconRes = R.drawable.ic_plus,
                title = "Soạn tin nhắn riêng...",
                accentColor = palette.accentEmerald
            ) {
                LiquidGlassBottomSheet.showTextInput(
                    context = this,
                    palette = palette,
                    title = "Từ chối kèm tin nhắn",
                    subtitle = "Gửi SMS nhanh tới ${currentAssessment?.displayNumber ?: rawNumber} và từ chối cuộc gọi",
                    hint = "Nhập lời nhắn của bạn...",
                    confirmLabel = "Gửi & Từ chối"
                ) { custom ->
                    if (custom.isNotBlank()) rejectIncomingWithSms(custom.trim())
                }
            }
        )
        LiquidGlassBottomSheet.showActions(
            context = this,
            palette = palette,
            title = "Từ chối kèm tin nhắn nhanh",
            subtitle = "Chọn 1 mẫu để tự động từ chối cuộc gọi và gửi SMS ngay",
            actions = actions
        )
    }

    private fun rejectIncomingWithSms(message: String) {
        vipFlash.stop()
        timerHandler.removeCallbacks(driveAutoAnswerRunnable)
        CallSessionBus.rejectWithSmsMessage(message)
        Toast.makeText(this, "Đã từ chối, máy đang gửi tin nhắn", Toast.LENGTH_SHORT).show()
    }

    companion object {
        /** Mở màn hình và nghe máy luôn (nút "Nghe" trên thông báo). */
        const val EXTRA_ANSWER_NOW = "answer_now"

        private const val TILE_SPEAKER = "Loa ngoài"
        private const val TILE_MUTE = "Tắt mic"
        private const val TILE_KEYPAD = "Bàn phím"
        private const val TILE_RECORD = "Ghi âm"
        private const val TILE_NOTE = "Ghi chú"
        private const val TILE_VOLUME = "Âm lượng"
        private const val TILE_HOLD = "Giữ máy"
        private const val TILE_ADD = "Gọi thêm"
        private const val END_NOTICE_MS = 1_100L
    }
}
