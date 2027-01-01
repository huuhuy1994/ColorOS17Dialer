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
import com.example.coloros17dialer.core.sensor.SmartCallGestureEngine
import com.example.coloros17dialer.core.spam.VietnamesePhoneClassifier
import com.example.coloros17dialer.core.util.DialCodes
import com.example.coloros17dialer.core.util.VipFlashController
import com.example.coloros17dialer.core.util.formatCallDuration
import com.example.coloros17dialer.core.storage.DialerPrefs
import com.example.coloros17dialer.core.voice.CallerVoiceAnnouncer
import com.example.coloros17dialer.service.CallSessionBus
import com.example.coloros17dialer.ui.glass.ReminderSheet
import com.example.coloros17dialer.ui.glass.CircleBitmapDrawable
import com.example.coloros17dialer.ui.glass.AudioWaveformView
import com.example.coloros17dialer.ui.glass.GlassActionBar
import com.example.coloros17dialer.ui.glass.GlassGrid
import com.example.coloros17dialer.ui.glass.GlassKeypadView
import com.example.coloros17dialer.ui.glass.RoundGlassAction
import com.example.coloros17dialer.ui.glass.avatarGlass
import com.example.coloros17dialer.ui.glass.letterAvatar
import com.example.coloros17dialer.ui.glass.setCappedTextSize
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
    private lateinit var secondaryAvatar: TextView
    private lateinit var secondaryCallStateTv: TextView
    private lateinit var btnMergeSecondary: TextView
    private lateinit var btnSwapSecondary: TextView
    private lateinit var btnAddCall: FrameLayout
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
    private var tiles: GlassGrid? = null
    private val padActions = HashMap<String, RoundGlassAction>()
    private var dtmfMasked = false
    private var keypadAccent = 0
    private lateinit var callBar: GlassActionBar
    private lateinit var keypadPane: LinearLayout
    private lateinit var callerChip: LinearLayout
    private lateinit var chipAvatar: TextView
    private lateinit var chipName: TextView
    private lateinit var chipNote: TextView
    private lateinit var maskBtn: ImageView
    private lateinit var dtmfCountTv: TextView
    private lateinit var btnMinimize: FrameLayout
    private var gestureMode = ""
    private var simPickerShownFor: Call? = null
    private var endingShown = false
    private val finishAfterEnd = Runnable { finish() }
    private var lastPowerPressMs = 0L
    private var savedRingVolumeBeforePickup: Int? = null
    private val dtmfHistory = StringBuilder()

    private lateinit var rootFrame: FrameLayout
    private lateinit var heroSection: LinearLayout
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
        onBackPressedDispatcher.addCallback(this, object : androidx.activity.OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (isDtmfOpen) { toggleDtmfSmooth(false); return }
                isEnabled = false
                onBackPressedDispatcher.onBackPressed()
                isEnabled = true
            }
        })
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
        rootFrame = FrameLayout(this).apply { clipChildren = false }
        UnifiedGlassTokens.attachScreen(rootFrame, palette)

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
            background = UnifiedGlassTokens.glassCard(palette, d, radiusDp = 20f, isCapsuleDock = true)
        }
        topCapsuleIcon = vecIcon(R.drawable.ic_shield_filled, 14f, palette.accentEmerald).apply {
            (layoutParams as LinearLayout.LayoutParams).marginEnd = dp(7f)
        }
        waveLeft = AudioWaveformView(this, palette.accentEmerald, phaseOffset = 0f).apply {
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(dp(28f), dp(16f)).apply { marginEnd = dp(6f) }
        }
        topCapsuleTv = TextView(this).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            fontFeatureSettings = "tnum"
            setTextColor(palette.textPrimary)
            text = "Cuộc gọi"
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
            FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, dp(40f), Gravity.CENTER)
        )

        btnMinimize = FrameLayout(this).apply {
            contentDescription = "Thu nhỏ cuộc gọi"
            layoutParams = FrameLayout.LayoutParams(dp(44f), dp(44f), Gravity.END or Gravity.CENTER_VERTICAL)
            background = UnifiedGlassTokens.glassCard(palette, d, radiusDp = 22f, isCapsuleDock = true)
            addView(
                vecIcon(R.drawable.ic_minimize_pip, 21f, palette.textPrimary),
                FrameLayout.LayoutParams(dp(21f), dp(21f), Gravity.CENTER)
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

        // Đối xứng với nút thu nhỏ: gọi thêm người, chỉ hiện khi đã có người nghe máy.
        btnAddCall = FrameLayout(this).apply {
            contentDescription = "Gọi thêm người"
            visibility = View.GONE
            layoutParams = FrameLayout.LayoutParams(dp(44f), dp(44f), Gravity.START or Gravity.CENTER_VERTICAL)
            background = UnifiedGlassTokens.glassCard(palette, d, radiusDp = 22f, isCapsuleDock = true)
            addView(
                vecIcon(R.drawable.ic_call_add, 21f, palette.textPrimary),
                FrameLayout.LayoutParams(dp(21f), dp(21f), Gravity.CENTER)
            )
            setOnClickListener {
                vibrateOnce(14L)
                openAddCall()
            }
        }
        UnifiedGlassTokens.attachSpringPress(btnAddCall)
        topHeaderBar.addView(btnAddCall)

        // 2. Center Hero Section: Glowing 3D Shield Medallion + Caller Title + Trust Badge + Dual-Ribbon Live Audio Wave!
        heroSection = LinearLayout(this).apply {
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
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f)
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
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 44f)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(if (palette.isDark) 0xFF8AF2C8.toInt() else palette.accentEmeraldDeep)
            background = avatarGlass(palette, d, 56f, palette.accentEmerald)
            visibility = View.GONE
        }
        emblemFrame.addView(avatarView, FrameLayout.LayoutParams(dp(112f), dp(112f), Gravity.CENTER))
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

        fun quick(icon: Int, label: String, tint: Int, act: () -> Unit) = RoundGlassAction(this, palette, icon, label, tint) { vibrateOnce(16L); act() }
        val accentInk = if (palette.isDark) palette.accentEmerald else palette.accentEmeraldDeep
        val btnQuickTrust = quick(R.drawable.ic_check_circle, "Tin cậy", accentInk) {
            if (!currentAssessment?.normalizedNumber.isNullOrEmpty()) {
                repo.trustNumber(rawNumber)
                currentAssessment = null
                Toast.makeText(this, "Đã thêm vào danh sách tin cậy", Toast.LENGTH_SHORT).show()
                quickTrustBtn?.visibility = View.GONE
            }
        }
        quickTrustBtn = btnQuickTrust
        val incomingRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            clipChildren = false
            fun put(v: View) = addView(v, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            put(quick(R.drawable.ic_sms_quick, "Nhắn tin", accentInk) { showQuickRejectSmsSheet() })
            put(quick(R.drawable.ic_alarm_callback, "Nhắc lại", accentInk) { remindLater() })
            put(btnQuickTrust)
            put(quick(R.drawable.ic_list_block, "Chặn", palette.textPrimary) {
                repo.blockNumber(rawNumber, "Chặn nhanh khi gọi đến")
                CallSessionBus.declineOrDisconnect()
            })
        }
        incomingControlsHost.clipChildren = false
        incomingControlsHost.addView(incomingRow, 0, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            marginStart = dp(18f); marginEnd = dp(18f); bottomMargin = dp(18f)
        })

        // 3B. Active In-Call 3x2 Glass Grid + Inline 3x4 DTMF + Wide Centered Coral "Kết thúc" Pill
        activeControlsHost = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
            visibility = View.GONE
            clipChildren = false
        }

        val grid = GlassGrid(this, palette, 3, dp(104f), TILES.map { (label, icon) -> GlassGrid.Item(icon, label = label) }) { i ->
            vibrateOnce(14L)
            handleActiveTileClick(TILES[i].first)
        }
        tiles = grid
        grid.cell(0).apply {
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
        keypadPane = buildCallKeypad()
        keypadPane.visibility = View.GONE

        callBar = GlassActionBar(this, palette)
            .red(R.drawable.ic_phone_end, "Kết thúc") {
                vibrateOnce(26L)
                CallSessionBus.declineOrDisconnect()
            }
        activeControlsHost.addView(grid, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        activeControlsHost.addView(callBar, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(12f) })
        refreshCallBar()

        // 1B. Multi-Call / Call Waiting Stacked Glass Banner (Visible when 2+ calls active)
        secondaryCallBanner = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12f), dp(8f), dp(10f), dp(8f))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(8f) }
            background = UnifiedGlassTokens.glassCard(palette, d, radiusDp = 30f)
            visibility = View.GONE
        }
        secondaryAvatar = letterAvatar(this, palette, "", 40f)
        secondaryCallBanner.addView(secondaryAvatar, LinearLayout.LayoutParams(dp(40f), dp(40f)).apply { marginEnd = dp(11f) })
        val secCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(8f) }
        }
        secondaryCallTitleTv = TextView(this).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(palette.textPrimary)
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
        }
        secondaryCallStateTv = TextView(this).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setTextColor(palette.textSecondary)
            maxLines = 1
        }
        secCol.addView(secondaryCallTitleTv)
        secCol.addView(secondaryCallStateTv)

        btnSwapSecondary = TextView(this).apply {
            text = "Chuyển"
            gravity = Gravity.CENTER
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(accentInk)
            setPadding(dp(13f), 0, dp(13f), 0)
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, dp(42f)).apply { marginEnd = dp(6f) }
            background = UnifiedGlassTokens.glassCard(palette, d, radiusDp = 21f)
            setOnClickListener {
                vibrateOnce(14L)
                CallSessionBus.swapCalls()
            }
        }
        btnMergeSecondary = TextView(this).apply {
            text = "Gộp"
            gravity = Gravity.CENTER
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(palette.textPrimary)
            setPadding(dp(13f), 0, dp(13f), 0)
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, dp(42f)).apply { marginEnd = dp(6f) }
            background = UnifiedGlassTokens.glassCard(palette, d, radiusDp = 21f)
            setOnClickListener {
                vibrateOnce(16L)
                if (!CallSessionBus.mergeConference()) {
                    Toast.makeText(this@InCallActivity, "Nhà mạng chưa hỗ trợ gộp nhánh này.", Toast.LENGTH_SHORT).show()
                }
            }
        }
        val btnEndSec = FrameLayout(this).apply {
            contentDescription = "Kết thúc cuộc gọi thứ hai"
            layoutParams = LinearLayout.LayoutParams(dp(42f), dp(42f))
            background = UnifiedGlassTokens.luminousActionButton(palette.accentCoral, palette.accentCoralDeep, d, radiusDp = 21f)
            addView(vecIcon(R.drawable.ic_phone_end, 20f, Color.WHITE), FrameLayout.LayoutParams(dp(20f), dp(20f), Gravity.CENTER))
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
        shellCol.addView(keypadPane, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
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

    /**
     * Bàn phím trong cuộc gọi. Phím nào bấm là tổng đài nhận ngay phím đó, nên không có nút xóa:
     * bấm nhầm thì bấm phím quay lại của tổng đài.
     */
    private fun buildCallKeypad(): LinearLayout {
        val d = resources.displayMetrics.density
        val accent = if (palette.isDark) palette.accentEmerald else palette.accentEmeraldDeep
        val pane = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            clipChildren = false
        }
        val chip = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(8f), dp(7f), dp(20f), dp(7f))
            background = UnifiedGlassTokens.glassCard(palette, d, radiusDp = 29f)
        }
        chipAvatar = letterAvatar(this, palette, "", 42f)
        chip.addView(chipAvatar, LinearLayout.LayoutParams(dp(42f), dp(42f)).apply { marginEnd = dp(11f) })
        val names = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        chipName = TextView(this).apply {
            setCappedTextSize(16f)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(palette.textPrimary)
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
            maxWidth = dp(210f)
        }
        chipNote = TextView(this).apply {
            setCappedTextSize(13f)
            setTextColor(palette.textSecondary)
            maxLines = 1
        }
        names.addView(chipName)
        names.addView(chipNote)
        chip.addView(names)
        callerChip = chip
        pane.addView(chip, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(14f) })
        pane.addView(View(this), LinearLayout.LayoutParams(1, 0, 1f))

        val digitsRow = FrameLayout(this)
        dtmfTypedTv = TextView(this).apply {
            setCappedTextSize(44f)
            typeface = Typeface.create("sans-serif-light", Typeface.NORMAL)
            setTextColor(palette.textPrimary)
            gravity = Gravity.CENTER
            isSingleLine = true
            ellipsize = android.text.TextUtils.TruncateAt.START
            includeFontPadding = false
            fontFeatureSettings = "tnum"
        }
        digitsRow.addView(dtmfTypedTv, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT).apply { marginStart = dp(50f); marginEnd = dp(50f) })
        maskBtn = ImageView(this).apply {
            setColorFilter(palette.textSecondary)
            setPadding(dp(12f), dp(12f), dp(12f), dp(12f))
            setOnClickListener {
                vibrateOnce(12L)
                dtmfMasked = !dtmfMasked
                refreshTyped()
            }
        }
        digitsRow.addView(maskBtn, FrameLayout.LayoutParams(dp(48f), dp(48f), Gravity.END or Gravity.CENTER_VERTICAL))
        pane.addView(digitsRow, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(54f)))
        dtmfCountTv = TextView(this).apply {
            setCappedTextSize(14.5f)
            setTextColor(palette.textSecondary)
            gravity = Gravity.CENTER
        }
        pane.addView(dtmfCountTv, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(4f) })
        pane.addView(View(this), LinearLayout.LayoutParams(1, 0, 1f))

        val actions = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; clipChildren = false }
        padActions.clear()
        listOf(TILE_MUTE to R.drawable.ic_call_mic_off, TILE_NOTE to R.drawable.ic_call_note, TILE_VOLUME to R.drawable.ic_call_volume, TILE_HOLD to R.drawable.ic_call_hold).forEach { (label, icon) ->
            val item = RoundGlassAction(this, palette, icon, label, palette.textPrimary) {
                vibrateOnce(14L)
                handleActiveTileClick(label)
            }
            padActions[label] = item
            actions.addView(item, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        }
        pane.addView(actions, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(18f) })

        pane.addView(GlassKeypadView(
            this, palette,
            mapOf('1' to "", '2' to "ABC", '3' to "DEF", '4' to "GHI", '5' to "JKL", '6' to "MNO", '7' to "PQRS", '8' to "TUV", '9' to "WXYZ"),
            GlassKeypadView.keyHeightPx(this)
        ) { ch ->
            vibrateOnce(12L)
            CallSessionBus.playDtmf(ch)
            dtmfHistory.append(ch)
            refreshTyped()
        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        refreshTyped()
        chipNote.setTextColor(palette.textSecondary)
        maskBtn.contentDescription = "Che số đã bấm"
        dtmfTypedTv.setTextColor(palette.textPrimary)
        if (!palette.isDark) dtmfCountTv.setTextColor(palette.textSecondary)
        keypadAccent = accent
        return pane
    }

    private fun refreshTyped() {
        val n = dtmfHistory.length
        dtmfTypedTv.text = when {
            n == 0 -> "Bấm phím"
            dtmfMasked -> "●".repeat(n.coerceAtMost(18))
            else -> dtmfHistory.toString()
        }
        dtmfTypedTv.alpha = if (n == 0) 0.45f else 1f
        dtmfTypedTv.letterSpacing = if (dtmfMasked && n > 0) 0.22f else 0f
        dtmfTypedTv.textSize = (if (n == 0) 30f else if (dtmfMasked) 20f else 42f)
        dtmfCountTv.text = when {
            n == 0 -> "Tổng đài nhận ngay từng phím"
            dtmfMasked -> "Đang che số · đã gửi $n phím"
            else -> "Đã gửi $n phím"
        }
        maskBtn.setImageResource(if (dtmfMasked) R.drawable.ic_g_eye_off else R.drawable.ic_g_eye)
        maskBtn.visibility = if (n == 0) View.INVISIBLE else View.VISIBLE
    }

    /** Nút bên trái và nút tròn đổi theo việc bàn phím đang mở hay đóng. */
    private fun refreshCallBar() {
        val accent = if (palette.isDark) palette.accentEmerald else palette.accentEmeraldDeep
        if (isDtmfOpen) {
            callBar.side(R.drawable.ic_chevron_down, "Ẩn bàn phím") { vibrateOnce(12L); toggleDtmfSmooth(false) }
            val route = CallSessionBus.audioRoute
            val on = route == CallAudioState.ROUTE_SPEAKER || route == CallAudioState.ROUTE_BLUETOOTH
            callBar.orb(R.drawable.ic_call_speaker, if (route == CallAudioState.ROUTE_BLUETOOTH) "Tai nghe" else "Loa", if (on) accent else palette.textPrimary) {
                vibrateOnce(14L)
                handleActiveTileClick(TILE_SPEAKER)
            }
            callBar.orb.contentDescription = if (on) "Loa ngoài đang bật" else "Bật loa ngoài"
        } else {
            callBar.side(R.drawable.ic_minimize_pip, "Thu nhỏ cuộc gọi") { btnMinimize.performClick() }
            callBar.orb(R.drawable.ic_call_add, "Thêm", palette.textPrimary) { vibrateOnce(14L); openAddCall() }
            callBar.orb.contentDescription = "Gọi thêm người"
        }
    }

    private fun toggleDtmfSmooth(showDtmf: Boolean) {
        isDtmfOpen = showDtmf
        heroSection.visibility = if (showDtmf) View.GONE else View.VISIBLE
        tiles?.visibility = if (showDtmf) View.GONE else View.VISIBLE
        refreshCallBar()
        refreshCallerChip()
        if (showDtmf) {
            liveRibbonWave.stopAnimating()
            UnifiedGlassTokens.springRevealView(keypadPane, slideFromY = dp(22f).toFloat(), startScale = 0.97f)
        } else {
            keypadPane.visibility = View.GONE
            if (lastUiMode == 2) liveRibbonWave.startAnimating()
            UnifiedGlassTokens.springRevealView(heroSection, slideFromY = -dp(12f).toFloat(), startScale = 0.98f)
            tiles?.let { UnifiedGlassTokens.springRevealView(it, slideFromY = dp(18f).toFloat(), startScale = 0.97f) }
        }
    }

    /** Hai cuộc gọi cùng lúc thì tấm trên đã có tên, không cần lặp lại. */
    private fun refreshCallerChip() {
        if (!::callerChip.isInitialized) return
        callerChip.visibility = if (secondaryCallBanner.visibility == View.VISIBLE) View.GONE else View.VISIBLE
        val name = tvCallerTitle.text?.toString().orEmpty()
        chipName.text = name
        chipAvatar.text = name.trim().firstOrNull { it.isLetterOrDigit() }?.uppercase() ?: "?"
        val a = currentAssessment
        chipNote.text = listOfNotNull(if (a?.contactName != null) a.displayNumber else a?.categoryLabel, a?.carrierName).filter { it.isNotBlank() }.joinToString(" · ")
    }

    private fun setTile(name: String, active: Boolean, caption: String) {
        val i = TILES.indexOfFirst { it.first == name }
        if (i >= 0) tiles?.set(i, active, caption)
        padActions[name]?.setState(active, caption)
    }

    /** Vẽ lại các ô theo trạng thái thật của hệ thống, không dựa vào lần bấm trước. */
    private fun refreshTiles() {
        if (tiles == null) return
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
        setTile(TILE_HOLD, held, if (held) "Đang giữ máy" else TILE_HOLD)
        refreshCallBar()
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
        if (isDtmfOpen) closeKeypadNow()
        if (lastUiMode == 0) {
            finish()
            return
        }
        topCapsuleTv.text = CallSessionBus.lastEndSummary ?: "Đã kết thúc"
        topCapsuleIcon.visibility = View.GONE
        waveLeft.visibility = View.GONE
        waveRight.visibility = View.GONE
        liveRibbonWave.visibility = View.INVISIBLE
        btnAddCall.visibility = View.GONE
        listOf(activeControlsHost, incomingControlsHost).forEach { it.alpha = 0.35f }
        timerHandler.postDelayed(finishAfterEnd, END_NOTICE_MS)
    }

    private fun closeKeypadNow() {
        isDtmfOpen = false
        keypadPane.visibility = View.GONE
        heroSection.visibility = View.VISIBLE
        heroSection.alpha = 1f
        tiles?.visibility = View.VISIBLE
        refreshCallBar()
    }

    /** Hẹn gọi lại rồi để chuông tắt; người gọi không thấy bị từ chối. */
    private fun remindLater() {
        val number = rawNumber
        val name = tvCallerTitle.text?.toString().orEmpty().ifBlank { number }
        ReminderSheet.show(this, palette, name, number) { ok, text ->
            Toast.makeText(this, if (ok) "Sẽ nhắc gọi lại $name $text" else "Chưa đặt được lời nhắc", Toast.LENGTH_LONG).show()
            if (ok) onFlipToSilence()
        }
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
        dtmfMasked = false
        refreshTyped()
        closeKeypadNow()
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
                secondaryAvatar.text = secondaryCallTitleTv.text.firstOrNull { it.isLetterOrDigit() }?.uppercase() ?: "?"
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
                UnifiedGlassTokens.attachScreen(rootFrame, palette, accent)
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
                medallionView.visibility = View.VISIBLE
                trustPillIcon.setImageResource(R.drawable.ic_lock_privacy)
                privacyUnlockBtn.visibility = View.VISIBLE
            } else {
                privacyUnlockBtn.visibility = View.GONE
            }

            refreshCallerChip()
            val targetMode = if (state == Call.STATE_RINGING) 1 else 2
            if (targetMode == 1 && isDtmfOpen) closeKeypadNow()
            val modeChanged = (targetMode != lastUiMode)
            lastUiMode = targetMode

            // Giữ sáng khi đổ chuông hoặc đang gọi đi; lúc nói chuyện thì để máy tự tắt màn hình.
            if (state == Call.STATE_ACTIVE || state == Call.STATE_HOLDING) {
                window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            } else {
                window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            }
            refreshTiles()
            val talking = state == Call.STATE_ACTIVE || state == Call.STATE_HOLDING
            btnAddCall.visibility = if (talking) View.VISIBLE else View.GONE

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
                    palette, d, radiusDp = 20f, tintColor = accent, tintStrength = 0.26f, isCapsuleDock = true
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
                medallionView.visibility = View.VISIBLE
            return
        }
        if (number == photoLookupNumber) return
        photoLookupNumber = number
        callerAvatar?.visibility = View.GONE
                medallionView.visibility = View.VISIBLE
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
                    avatarView.background = avatarGlass(palette, resources.displayMetrics.density, 56f, palette.accentEmerald)
                }
                avatarView.visibility = View.VISIBLE
                medallionView.visibility = View.INVISIBLE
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
        private const val TILE_NOTE = "Ghi chú"
        private const val TILE_VOLUME = "Âm lượng"
        private const val TILE_HOLD = "Giữ máy"
        private const val END_NOTICE_MS = 1_100L
        private val TILES = listOf(
            TILE_SPEAKER to R.drawable.ic_call_speaker, TILE_MUTE to R.drawable.ic_call_mic_off, TILE_KEYPAD to R.drawable.ic_nav_keypad,
            TILE_NOTE to R.drawable.ic_call_note, TILE_VOLUME to R.drawable.ic_call_volume, TILE_HOLD to R.drawable.ic_call_hold
        )
    }
}
