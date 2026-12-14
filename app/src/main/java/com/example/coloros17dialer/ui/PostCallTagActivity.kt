package com.example.coloros17dialer.ui

import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.Gravity
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.example.coloros17dialer.core.model.CallerTrustLevel
import com.example.coloros17dialer.core.spam.VietnamesePhoneClassifier
import com.example.coloros17dialer.core.storage.DialerPrefs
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

        val root = FrameLayout(this).apply {
            setOnClickListener { finish() }
        }

        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18f), dp(16f), dp(18f), dp(16f))
            background = UnifiedGlassTokens.floatingDockCapsule(palette, d, radiusDp = 24f)
            setOnClickListener { /* consume click */ }
        }

        card.addView(TextView(this).apply {
            text = "🏷 Gắn nhãn nhanh số lạ: $display"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(palette.textPrimary)
        })

        card.addView(TextView(this).apply {
            text = "Giúp Khiên AI tự nhận diện cuộc gọi tiếp theo từ số này"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setTextColor(palette.textSecondary)
            setPadding(0, dp(4f), 0, dp(12f))
        })

        val tags = listOf(
            Triple("🚫 Lừa đảo / Spam", CallerTrustLevel.SCAM_BLOCKED, palette.accentCoral),
            Triple("⚠ Quảng cáo / BĐS", CallerTrustLevel.SUSPICIOUS_ANNOY, palette.accentAmber),
            Triple("📦 Shipper / Giao hàng", CallerTrustLevel.VERIFIED_UTILITY, palette.accentEmerald),
            Triple("✓ Số an toàn", CallerTrustLevel.CONTACT, palette.accentCobalt)
        )

        for ((label, level, color) in tags) {
            val pill = TextView(this).apply {
                text = label
                gravity = Gravity.CENTER
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
                typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                setTextColor(Color.WHITE)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    dp(42f)
                ).apply { bottomMargin = dp(8f) }
                background = UnifiedGlassTokens.solidPill(color, d, radiusDp = 16f)
                setOnClickListener {
                    autoCloseHandler.removeCallbacksAndMessages(null)
                    val cleanTag = label.substringAfter(" ")
                    prefs.saveUserTag(norm, cleanTag, level)
                    Toast.makeText(this@PostCallTagActivity, "Đã gắn nhãn '$cleanTag' cho $display", Toast.LENGTH_SHORT).show()
                    finish()
                }
            }
            card.addView(pill)
        }

        val lp = FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.WRAP_CONTENT,
            Gravity.BOTTOM
        ).apply {
            marginStart = dp(16f)
            marginEnd = dp(16f)
            bottomMargin = dp(24f)
        }
        root.addView(card, lp)
        setContentView(root)

        autoCloseHandler.postDelayed({ if (!isFinishing) finish() }, 7000L)
    }

    override fun onDestroy() {
        autoCloseHandler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }
}
