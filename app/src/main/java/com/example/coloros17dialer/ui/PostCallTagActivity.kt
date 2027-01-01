package com.example.coloros17dialer.ui

import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.example.coloros17dialer.R
import com.example.coloros17dialer.core.model.CallerTrustLevel
import com.example.coloros17dialer.core.spam.VietnamesePhoneClassifier
import com.example.coloros17dialer.core.data.SystemBlockedNumberSync
import com.example.coloros17dialer.core.storage.DialerPrefs
import com.example.coloros17dialer.core.util.ZaloLauncher
import com.example.coloros17dialer.ui.glass.GlassActionBar
import com.example.coloros17dialer.ui.glass.GlassGrid
import com.example.coloros17dialer.ui.glass.LiquidGlassBottomSheet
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

        class Tag(val icon: Int, val short: String, val label: String, val level: CallerTrustLevel)
        val tags = listOf(
            Tag(R.drawable.ic_g_home, "Shipper", "Shipper / Giao hàng", CallerTrustLevel.VERIFIED_UTILITY),
            Tag(R.drawable.ic_nav_contacts, "Người quen", "Số an toàn", CallerTrustLevel.CONTACT),
            Tag(R.drawable.ic_tag_label, "Khách hàng", "Khách hàng", CallerTrustLevel.CONTACT),
            Tag(R.drawable.ic_status_warning, "Làm phiền", "Quảng cáo / BĐS", CallerTrustLevel.SUSPICIOUS_ANNOY),
            Tag(R.drawable.ic_list_block, "Lừa đảo", "Lừa đảo / Spam", CallerTrustLevel.SCAM_BLOCKED),
            Tag(R.drawable.ic_zalo_chat, "Nhắn Zalo", "", CallerTrustLevel.NEUTRAL_UNKNOWN)
        )
        var picked = -1
        val closer = Runnable { if (!isFinishing) finish() }
        val bar = GlassActionBar(this, palette, 60f)
        fun paintMain() {
            bar.green(R.drawable.ic_g_check, if (picked < 0) "Chọn một nhãn" else "Lưu nhãn") {
                val tag = tags.getOrNull(picked) ?: return@green
                autoCloseHandler.removeCallbacksAndMessages(null)
                prefs.saveUserTag(norm, tag.label, tag.level)
                if (prefs.autoSyncSystemBlocked) {
                    if (tag.level == CallerTrustLevel.SCAM_BLOCKED) SystemBlockedNumberSync.pushNumberToSystem(this, norm)
                    else SystemBlockedNumberSync.removeNumberFromSystem(this, norm)
                }
                Toast.makeText(this, "Đã lưu nhãn ${tag.short} cho $display", Toast.LENGTH_SHORT).show()
                finish()
            }
            bar.main.alpha = if (picked < 0) 0.55f else 1f
        }
        paintMain()
        lateinit var grid: GlassGrid
        grid = GlassGrid(this, palette, 3, dp(92f), tags.map { GlassGrid.Item(it.icon, label = it.short) }, 28f) { i ->
            // Đang chọn thì không tự đóng nữa
            autoCloseHandler.removeCallbacksAndMessages(null)
            if (tags[i].label.isEmpty()) {
                ZaloLauncher.openZaloChat(this, raw)
                finish()
                return@GlassGrid
            }
            picked = i
            grid.choose(i)
            paintMain()
        }
        LiquidGlassBottomSheet.showPanel(this, palette, "Số này là ai?", display, grid, bar) { dialog ->
            bar.side(R.drawable.ic_g_close, "Đóng") { dialog.dismiss() }
            dialog.setOnDismissListener { finish() }
        }
        autoCloseHandler.postDelayed(closer, 9000L)
    }

    override fun onDestroy() {
        autoCloseHandler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }
}
