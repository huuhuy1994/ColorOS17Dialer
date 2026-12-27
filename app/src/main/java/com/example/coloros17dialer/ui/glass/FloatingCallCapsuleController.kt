package com.example.coloros17dialer.ui.glass

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.example.coloros17dialer.R
import com.example.coloros17dialer.core.record.CallRecorder
import com.example.coloros17dialer.core.storage.DialerPrefs
import com.example.coloros17dialer.core.util.formatCallDuration
import com.example.coloros17dialer.service.CallSessionBus
import com.example.coloros17dialer.ui.InCallActivity
import kotlin.math.abs

/**
 * 120Hz Spring-Animated Floating Liquid Glass Mini Capsule (matching Screen 4 of the v3.0 blueprint).
 */
class FloatingCallCapsuleController(private val context: Context) {

    private val wm = context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager
    private val mainHandler = Handler(Looper.getMainLooper())

    private var capsuleRoot: View? = null
    private var params: WindowManager.LayoutParams? = null
    private var waveform: AudioWaveformView? = null
    private var tvLabel: TextView? = null
    private var callerDisplay: String = "Đang gọi"
    private var muteIcon: ImageView? = null
    private var muteTint: (Boolean) -> Int = { Color.WHITE }

    private val timerTick = object : Runnable {
        override fun run() {
            if (capsuleRoot == null) return
            val start = CallSessionBus.callConnectedAtMs
            val timeStr = if (start > 0L) {
                formatCallDuration(System.currentTimeMillis() - start)
            } else {
                "Đang gọi"
            }
            val shortName = if (callerDisplay.length > 14) callerDisplay.take(13) + "…" else callerDisplay
            val recMark = if (CallRecorder.isRecording) "● " else ""
            tvLabel?.text = "$recMark$shortName · $timeStr"
            // Mic có thể được tắt từ màn hình gọi hoặc tai nghe, nên luôn đọc lại trạng thái thật.
            muteIcon?.setColorFilter(muteTint(CallSessionBus.isMuted))
            mainHandler.postDelayed(this, 1000L)
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    fun show(displayName: String) {
        val prefs = DialerPrefs(context)
        if (!prefs.floatingMiniCapsuleEnabled) return
        if (!Settings.canDrawOverlays(context)) return
        if (CallSessionBus.activeCall == null) return

        callerDisplay = displayName.ifBlank { "Đang gọi" }
        if (capsuleRoot != null) {
            mainHandler.removeCallbacks(timerTick)
            mainHandler.post(timerTick)
            return
        }

        val palette = UnifiedGlassTokens.buildPalette(context, prefs)
        val d = context.resources.displayMetrics.density
        fun dp(v: Float) = (v * d).toInt()

        val pill = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12f), dp(8f), dp(8f), dp(8f))
            val solidBase = android.graphics.drawable.GradientDrawable().apply {
                cornerRadius = dp(26f).toFloat()
                setColor(
                    Color.argb(
                        242,
                        Color.red(palette.bgBottom),
                        Color.green(palette.bgBottom),
                        Color.blue(palette.bgBottom)
                    )
                )
            }
            val glass = UnifiedGlassTokens.glassCard(
                palette = palette,
                density = d,
                radiusDp = 26f,
                tintColor = palette.accentEmerald,
                tintStrength = 0.22f,
                isCapsuleDock = true
            )
            background = android.graphics.drawable.LayerDrawable(arrayOf(solidBase, glass))
            elevation = 10f * d
        }

        val wf = AudioWaveformView(context, palette.accentEmerald, phaseOffset = 0.5f).apply {
            layoutParams = LinearLayout.LayoutParams(dp(24f), dp(16f)).apply { marginEnd = dp(8f) }
        }
        wf.startAnimating()
        waveform = wf

        val label = TextView(context).apply {
            text = "$callerDisplay · 00:00"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(palette.textPrimary)
            maxLines = 1
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { marginEnd = dp(10f) }
        }
        tvLabel = label

        val btnMute = FrameLayout(context).apply {
            layoutParams = LinearLayout.LayoutParams(dp(30f), dp(30f)).apply { marginEnd = dp(6f) }
            background = UnifiedGlassTokens.glassCard(palette, d, radiusDp = 15f)
            val iv = ImageView(context).apply {
                setImageResource(R.drawable.ic_call_mic_off)
                setColorFilter(palette.textSecondary)
                scaleType = ImageView.ScaleType.FIT_CENTER
            }
            addView(iv, FrameLayout.LayoutParams(dp(15f), dp(15f), Gravity.CENTER))
            muteIcon = iv
            muteTint = { muted -> if (muted) palette.accentAmber else palette.textSecondary }
            iv.setColorFilter(muteTint(CallSessionBus.isMuted))
            contentDescription = "Bật hoặc tắt mic"
            setOnClickListener {
                val next = !CallSessionBus.isMuted
                CallSessionBus.setMuted(next)
                iv.setColorFilter(muteTint(next))
            }
        }

        val btnEnd = FrameLayout(context).apply {
            layoutParams = LinearLayout.LayoutParams(dp(30f), dp(30f))
            background = UnifiedGlassTokens.luminousActionButton(palette.accentCoral, palette.accentCoralDeep, d, radiusDp = 15f)
            addView(
                ImageView(context).apply {
                    setImageResource(R.drawable.ic_phone_end)
                    setColorFilter(Color.WHITE)
                    scaleType = ImageView.ScaleType.FIT_CENTER
                },
                FrameLayout.LayoutParams(dp(15f), dp(15f), Gravity.CENTER)
            )
            setOnClickListener {
                CallSessionBus.declineOrDisconnect()
                hide()
            }
        }

        pill.addView(wf)
        pill.addView(label)
        pill.addView(btnMute)
        pill.addView(btnEnd)

        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            x = 0
            y = dp(48f)
        }

        var startX = 0
        var startY = 0
        var touchX = 0f
        var touchY = 0f
        var moved = false

        pill.setOnTouchListener { _, ev ->
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    startX = lp.x
                    startY = lp.y
                    touchX = ev.rawX
                    touchY = ev.rawY
                    moved = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (ev.rawX - touchX).toInt()
                    val dy = (ev.rawY - touchY).toInt()
                    if (abs(dx) > dp(6f) || abs(dy) > dp(6f)) moved = true
                    if (moved) {
                        lp.x = startX + dx
                        lp.y = startY + dy
                        try {
                            wm?.updateViewLayout(pill, lp)
                        } catch (_: Throwable) {
                        }
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (!moved) openFullCallScreen()
                    true
                }
                else -> false
            }
        }

        try {
            wm?.addView(pill, lp)
            capsuleRoot = pill
            params = lp
            UnifiedGlassTokens.springRevealView(pill, slideFromY = -dp(18f).toFloat(), startScale = 0.84f)
            mainHandler.post(timerTick)
        } catch (_: Throwable) {
            wf.stopAnimating()
        }
    }

    fun hide() {
        mainHandler.removeCallbacks(timerTick)
        waveform?.stopAnimating()
        waveform = null
        muteIcon = null
        val root = capsuleRoot ?: return
        capsuleRoot = null
        params = null
        try {
            wm?.removeView(root)
        } catch (_: Throwable) {
        }
    }

    private fun openFullCallScreen() {
        hide()
        try {
            val intent = Intent(context, InCallActivity::class.java).apply {
                addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP or
                        Intent.FLAG_ACTIVITY_REORDER_TO_FRONT
                )
            }
            context.startActivity(intent)
        } catch (_: Throwable) {
        }
    }
}
