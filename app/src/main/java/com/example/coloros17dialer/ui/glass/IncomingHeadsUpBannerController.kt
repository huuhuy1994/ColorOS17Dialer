package com.example.coloros17dialer.ui.glass

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.provider.Settings
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.example.coloros17dialer.R
import com.example.coloros17dialer.core.model.CallerAssessment
import com.example.coloros17dialer.core.model.CallerTrustLevel
import com.example.coloros17dialer.core.storage.DialerPrefs
import com.example.coloros17dialer.service.CallSessionBus
import com.example.coloros17dialer.ui.InCallActivity

/**
 * Compact 120Hz Floating Liquid Glass Heads-Up Banner for incoming calls while the user is
 * actively using another app (Zalo, YouTube, Games). Tapping the banner expands InCallActivity;
 * tapping the green/red orbs answers or declines in 1 tap without leaving the current app!
 */
class IncomingHeadsUpBannerController(private val context: Context) {

    private val wm = context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager
    private var bannerRoot: View? = null

    val isShowing: Boolean get() = bannerRoot != null

    fun show(assessment: CallerAssessment, preCallContext: String? = null): Boolean {
        if (!Settings.canDrawOverlays(context)) return false
        hide()

        val prefs = DialerPrefs(context)
        val palette = UnifiedGlassTokens.buildPalette(context, prefs)
        val accent = UnifiedGlassTokens.trustAccentColor(assessment.trustLevel, palette)
        val d = context.resources.displayMetrics.density
        fun dp(v: Float) = (v * d).toInt()

        val card = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14f), dp(12f), dp(12f), dp(12f))
            // Thẻ nằm đè lên ứng dụng khác nên cần lớp nền đặc phía dưới lớp kính để chữ luôn đọc rõ.
            val solidBase = GradientDrawable().apply {
                cornerRadius = 24f * d
                setColor(
                    Color.argb(
                        244,
                        Color.red(palette.bgBottom),
                        Color.green(palette.bgBottom),
                        Color.blue(palette.bgBottom)
                    )
                )
            }
            val glass = UnifiedGlassTokens.glassCard(
                palette = palette,
                density = d,
                radiusDp = 24f,
                tintColor = accent,
                tintStrength = 0.22f,
                isCapsuleDock = true
            )
            background = LayerDrawable(arrayOf(solidBase, glass))
            elevation = 14f * d
            setOnClickListener { expandFullInCallUi() }
        }

        // Left trust orb
        val iconRes = when (assessment.trustLevel) {
            CallerTrustLevel.SCAM_BLOCKED -> R.drawable.ic_status_blocked
            CallerTrustLevel.SUSPICIOUS_ANNOY -> R.drawable.ic_status_warning
            CallerTrustLevel.VERIFIED_UTILITY -> R.drawable.ic_status_verified
            else -> R.drawable.ic_shield_check
        }
        val avatarBox = FrameLayout(context).apply {
            layoutParams = LinearLayout.LayoutParams(dp(42f), dp(42f)).apply { marginEnd = dp(11f) }
            background = UnifiedGlassTokens.glassCard(palette, d, radiusDp = 21f, tintColor = accent, tintStrength = 0.44f)
            addView(
                ImageView(context).apply {
                    setImageResource(iconRes)
                    setColorFilter(Color.WHITE)
                    scaleType = ImageView.ScaleType.FIT_CENTER
                },
                FrameLayout.LayoutParams(dp(20f), dp(20f), Gravity.CENTER)
            )
        }

        // Center caller identity + risk/context subtitle
        val col = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = dp(8f)
            }
        }
        // Bật "Ẩn thông tin trên màn hình khóa" không ảnh hưởng ở đây vì thẻ chỉ hiện khi máy đã mở khóa.
        val titleStr = assessment.titleText

        col.addView(TextView(context).apply {
            text = titleStr
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(palette.textPrimary)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        })

        val subStr = when {
            assessment.riskScore >= 45 -> "Rủi ro ${assessment.riskScore}/100 · ${assessment.categoryLabel}"
            !preCallContext.isNullOrBlank() -> preCallContext
            else -> "${assessment.displayNumber} · ${assessment.carrierName}"
        }
        col.addView(TextView(context).apply {
            text = subStr
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            setTextColor(if (assessment.riskScore >= 45) accent else palette.textSecondary)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        })

        // Right 1-tap Decline & Answer orbs
        val btnDecline = FrameLayout(context).apply {
            contentDescription = "Từ chối"
            layoutParams = LinearLayout.LayoutParams(dp(42f), dp(42f)).apply { marginEnd = dp(8f) }
            background = UnifiedGlassTokens.luminousActionButton(palette.accentCoral, palette.accentCoralDeep, d, radiusDp = 21f)
            addView(
                ImageView(context).apply {
                    setImageResource(R.drawable.ic_phone_end)
                    setColorFilter(Color.WHITE)
                    scaleType = ImageView.ScaleType.FIT_CENTER
                },
                FrameLayout.LayoutParams(dp(20f), dp(20f), Gravity.CENTER)
            )
            setOnClickListener {
                hide()
                CallSessionBus.declineOrDisconnect()
            }
        }

        val btnAnswer = FrameLayout(context).apply {
            contentDescription = "Nghe máy"
            layoutParams = LinearLayout.LayoutParams(dp(42f), dp(42f))
            background = UnifiedGlassTokens.luminousActionButton(palette.accentEmerald, palette.accentEmeraldDeep, d, radiusDp = 21f)
            addView(
                ImageView(context).apply {
                    setImageResource(R.drawable.ic_phone_filled)
                    setColorFilter(Color.WHITE)
                    scaleType = ImageView.ScaleType.FIT_CENTER
                },
                FrameLayout.LayoutParams(dp(19f), dp(19f), Gravity.CENTER)
            )
            setOnClickListener {
                hide()
                CallSessionBus.answerCall()
                expandFullInCallUi()
            }
        }

        card.addView(avatarBox)
        card.addView(col)
        card.addView(btnDecline)
        card.addView(btnAnswer)

        val screenW = context.resources.displayMetrics.widthPixels
        val lp = WindowManager.LayoutParams(
            screenW - dp(24f),
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            y = dp(42f)
        }

        return try {
            wm?.addView(card, lp)
            bannerRoot = card
            UnifiedGlassTokens.springRevealView(card, slideFromY = -dp(26f).toFloat(), startScale = 0.92f)
            true
        } catch (_: Throwable) {
            false
        }
    }

    fun hide() {
        val root = bannerRoot ?: return
        bannerRoot = null
        try {
            wm?.removeView(root)
        } catch (_: Throwable) {
        }
    }

    private fun expandFullInCallUi() {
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
