package com.example.coloros17dialer.ui

import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.Gravity
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.example.coloros17dialer.R
import com.example.coloros17dialer.core.model.CallerTrustLevel
import com.example.coloros17dialer.core.spam.VietnamesePhoneClassifier
import com.example.coloros17dialer.core.data.SystemBlockedNumberSync
import com.example.coloros17dialer.core.storage.DialerPrefs
import com.example.coloros17dialer.core.util.ZaloLauncher
import com.example.coloros17dialer.ui.glass.UnifiedGlassTokens

class PostCallTagActivity : AppCompatActivity() {

    private val autoCloseHandler = Handler(Looper.getMainLooper())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val raw = intent.getStringExtra("raw_number") ?: ""
        val norm = VietnamesePhoneClassifier.normalizeNumber(raw)
        val display = VietnamesePhoneClassifier.formatDisplayNumber(raw)
        if (norm.isEmpty()) {
            finish()
            return
        }

        val prefs = DialerPrefs(this)
        val palette = UnifiedGlassTokens.buildPalette(this, prefs)
        val d = resources.displayMetrics.density
        fun dp(v: Float) = (v * d).toInt()

        val root = FrameLayout(this).apply { setOnClickListener { finish() } }

        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18f), dp(16f), dp(18f), dp(16f))
            background = UnifiedGlassTokens.glassCard(palette, d, radiusDp = 24f, isCapsuleDock = true)
            setOnClickListener { /* consume */ }
        }

        card.addView(TextView(this).apply {
            text = "Gắn nhãn số lạ · $display"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(palette.textPrimary)
        })

        card.addView(TextView(this).apply {
            text = "Giúp Khiên AI tự động nhận diện cho các cuộc gọi sau"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setTextColor(palette.textSecondary)
            setPadding(0, dp(3f), 0, dp(12f))
        })

        val tags = listOf(
            Triple(R.drawable.ic_status_blocked, "Lừa đảo / Spam", CallerTrustLevel.SCAM_BLOCKED to palette.accentCoral),
            Triple(R.drawable.ic_status_warning, "Quảng cáo / BĐS", CallerTrustLevel.SUSPICIOUS_ANNOY to palette.accentAmber),
            Triple(R.drawable.ic_status_verified, "Shipper / Giao hàng", CallerTrustLevel.VERIFIED_UTILITY to palette.accentEmerald),
            Triple(R.drawable.ic_nav_contacts, "Số an toàn", CallerTrustLevel.CONTACT to palette.accentCobalt)
        )

        for ((iconRes, label, pair) in tags) {
            val (level, color) = pair
            val pill = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    dp(44f)
                ).apply { bottomMargin = dp(8f) }
                background = UnifiedGlassTokens.glassCard(palette, d, radiusDp = 16f, tintColor = color, tintStrength = 0.36f)
                addView(ImageView(this@PostCallTagActivity).apply {
                    setImageResource(iconRes)
                    setColorFilter(Color.WHITE)
                    layoutParams = LinearLayout.LayoutParams(dp(16f), dp(16f)).apply { marginEnd = dp(8f) }
                })
                addView(TextView(this@PostCallTagActivity).apply {
                    text = label
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
                    typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                    setTextColor(Color.WHITE)
                })
                setOnClickListener {
                    autoCloseHandler.removeCallbacksAndMessages(null)
                    prefs.saveUserTag(norm, label, level)
                    if (prefs.autoSyncSystemBlocked) {
                        if (level == CallerTrustLevel.SCAM_BLOCKED) SystemBlockedNumberSync.pushNumberToSystem(this@PostCallTagActivity, norm)
                        else SystemBlockedNumberSync.removeNumberFromSystem(this@PostCallTagActivity, norm)
                    }
                    Toast.makeText(this@PostCallTagActivity, "Đã gắn nhãn '$label' cho $display", Toast.LENGTH_SHORT).show()
                    finish()
                }
            }
            UnifiedGlassTokens.attachSpringPress(pill)
            card.addView(pill)
        }

        val zaloRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(42f)
            ).apply { topMargin = dp(2f) }
            background = UnifiedGlassTokens.glassCard(palette, d, radiusDp = 16f, tintColor = palette.accentCobalt, tintStrength = 0.20f)
            addView(ImageView(this@PostCallTagActivity).apply {
                setImageResource(R.drawable.ic_zalo_chat)
                setColorFilter(palette.accentCobalt)
                layoutParams = LinearLayout.LayoutParams(dp(16f), dp(16f)).apply { marginEnd = dp(8f) }
            })
            addView(TextView(this@PostCallTagActivity).apply {
                text = "Nhắn Zalo 1 chạm"
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                setTextColor(palette.textPrimary)
            })
            setOnClickListener {
                autoCloseHandler.removeCallbacksAndMessages(null)
                ZaloLauncher.openZaloChat(this@PostCallTagActivity, raw)
                finish()
            }
        }
        UnifiedGlassTokens.attachSpringPress(zaloRow)
        card.addView(zaloRow)

        val lp = FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.WRAP_CONTENT,
            Gravity.BOTTOM
        ).apply {
            marginStart = dp(16f)
            marginEnd = dp(16f)
            bottomMargin = dp(28f)
        }
        root.addView(card, lp)
        setContentView(root)

        autoCloseHandler.postDelayed({ if (!isFinishing) finish() }, 7500L)
    }

    override fun onDestroy() {
        autoCloseHandler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }
}
