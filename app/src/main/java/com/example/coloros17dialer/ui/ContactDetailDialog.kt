package com.example.coloros17dialer.ui

import android.app.Activity
import android.app.Dialog
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.provider.CallLog
import android.util.TypedValue
import android.view.Gravity
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import com.example.coloros17dialer.R
import com.example.coloros17dialer.core.model.ContactItem
import com.example.coloros17dialer.core.model.RecentCallItem
import com.example.coloros17dialer.core.spam.VietnamesePhoneClassifier
import com.example.coloros17dialer.core.util.CallTimeText
import com.example.coloros17dialer.ui.glass.GlassActionBar
import com.example.coloros17dialer.ui.glass.GlassRows
import com.example.coloros17dialer.ui.glass.LiquidGlassBottomSheet
import com.example.coloros17dialer.ui.glass.ReminderSheet
import com.example.coloros17dialer.ui.glass.RoundGlassAction
import com.example.coloros17dialer.ui.glass.letterAvatar
import com.example.coloros17dialer.ui.glass.UnifiedGlassTokens

/** Các thao tác mà màn chi tiết liên hệ gọi ngược về màn hình chính. */
class ContactDetailActions(
    val call: (String, Int?) -> Unit,
    val sms: (String) -> Unit,
    val zalo: (String) -> Unit,
    val toggleStar: () -> Unit,
    val edit: () -> Unit,
    val block: (String) -> Unit,
    val loadNote: (String) -> String,
    val saveNote: (String, String) -> Unit,
    val bindPhoto: (TextView, String?) -> Unit
)

/** Màn chi tiết liên hệ theo phong cách kính ColorOS 17. */
object ContactDetailDialog {

    fun show(
        activity: Activity,
        palette: UnifiedGlassTokens.Palette,
        contact: ContactItem,
        history: List<RecentCallItem>,
        simCount: Int,
        actions: ContactDetailActions
    ) {
        val d = activity.resources.displayMetrics.density
        fun dp(v: Float) = (v * d).toInt()
        val dialog = Dialog(activity, android.R.style.Theme_DeviceDefault_NoActionBar)

        fun text(value: String, size: Float, color: Int, bold: Boolean = false): TextView =
            TextView(activity).apply {
                this.text = value
                setTextSize(TypedValue.COMPLEX_UNIT_SP, size)
                setTextColor(color)
                if (bold) typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            }

        fun matchWrap(topMargin: Float = 0f): LinearLayout.LayoutParams =
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { this.topMargin = dp(topMargin) }

        val accent = if (palette.isDark) palette.accentEmerald else palette.accentEmeraldDeep
        val column = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            clipChildren = false
            setPadding(dp(14f), dp(26f), dp(14f), dp(112f))
        }

        // Ảnh đại diện và tên
        val avatar = letterAvatar(activity, palette, contact.name, 116f, if (contact.isStarred) palette.accentAmber else palette.accentEmerald)
        actions.bindPhoto(avatar, contact.photoUri)
        column.addView(avatar, LinearLayout.LayoutParams(dp(116f), dp(116f)).apply { gravity = Gravity.CENTER_HORIZONTAL })
        column.addView(text(contact.name, 29f, palette.textPrimary, true).apply { gravity = Gravity.CENTER }, matchWrap(16f))
        val numbers = listOf(contact) + contact.extraNumbers
        column.addView(
            text(
                if (numbers.size > 1) "${numbers.size} số điện thoại"
                else "${VietnamesePhoneClassifier.formatDisplayNumber(contact.normalizedNumber)} · ${VietnamesePhoneClassifier.detectVietnameseCarrier(contact.normalizedNumber)}".trim(' ', '·'),
                15.5f, palette.textSecondary
            ).apply { gravity = Gravity.CENTER },
            matchWrap(4f)
        )

        // Hàng thao tác nhanh
        val quick = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL; clipChildren = false }
        fun action(icon: Int, label: String, close: Boolean = true, onClick: () -> Unit) {
            quick.addView(RoundGlassAction(activity, palette, icon, label, accent) {
                if (close) dialog.dismiss()
                onClick()
            }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        }
        var noteLine: TextView? = null
        fun editNote() = LiquidGlassBottomSheet.showTextInput(
            context = activity,
            palette = palette,
            title = "Ghi chú",
            subtitle = "Hiện lại khi ${contact.name} gọi đến",
            hint = "Ví dụ: hỏi lại lịch giao hàng",
            initialText = actions.loadNote(contact.normalizedNumber)
        ) { value ->
            actions.saveNote(contact.normalizedNumber, value.trim())
            noteLine?.text = value.trim().ifBlank { "Chưa có" }
        }
        action(R.drawable.ic_sms_quick, "Nhắn tin") { actions.sms(contact.normalizedNumber) }
        action(R.drawable.ic_chat_multi, "Chat") { actions.zalo(contact.normalizedNumber) }
        action(R.drawable.ic_call_note, "Ghi chú", close = false) { editNote() }
        action(R.drawable.ic_share_vcard, "Chia sẻ", close = false) {
            val send = Intent(Intent.ACTION_SEND).setType("text/plain")
                .putExtra(Intent.EXTRA_TEXT, (listOf(contact.name) + numbers.map { it.phoneNumber }).joinToString("\n"))
            try { activity.startActivity(Intent.createChooser(send, "Chia sẻ liên hệ")) } catch (_: Throwable) { }
        }
        column.addView(quick, matchWrap(22f))

        // Nhiều số: mỗi số một hàng, chạm để gọi
        if (numbers.size > 1) column.addView(GlassRows(activity, palette).apply {
            numbers.forEach { item -> add(R.drawable.ic_phone_filled, item.phoneNumber) { dialog.dismiss(); actions.call(item.normalizedNumber, null) } }
        }, matchWrap(22f))

        // Lịch sử gần đây và các việc khác
        val rows = GlassRows(activity, palette)
        for (call in history.take(4)) {
            val kind = when (call.callType) {
                CallLog.Calls.OUTGOING_TYPE -> "Gọi đi"
                CallLog.Calls.MISSED_TYPE -> "Gọi nhỡ"
                CallLog.Calls.REJECTED_TYPE -> "Đã từ chối"
                CallLog.Calls.BLOCKED_TYPE -> "Đã chặn"
                else -> "Gọi đến"
            }
            val length = when {
                call.durationSec >= 60 -> "${call.durationSec / 60}p${(call.durationSec % 60).toString().padStart(2, '0')}s"
                call.durationSec > 0 -> "${call.durationSec}s"
                else -> ""
            }
            rows.add(R.drawable.ic_nav_recents, kind, note = listOf(CallTimeText.ago(call.timestampMs, System.currentTimeMillis()), call.simSlotLabel, length).filter { it.isNotBlank() }.joinToString(" · "), onClick = null)
        }
        noteLine = rows.add(R.drawable.ic_call_note, "Ghi chú", note = actions.loadNote(contact.normalizedNumber).ifBlank { "Chưa có" }) { editNote() }.tag as? TextView
        rows.add(R.drawable.ic_alarm_callback, "Nhắc gọi lại") {
            ReminderSheet.show(activity, palette, contact.name, contact.normalizedNumber) { ok, spoken ->
                Toast.makeText(activity, if (ok) "Sẽ nhắc gọi lại ${contact.name} $spoken" else "Không đặt được lời nhắc", Toast.LENGTH_LONG).show()
            }
        }
        rows.add(R.drawable.ic_edit_pen, "Sửa liên hệ") { dialog.dismiss(); actions.edit() }
        rows.add(R.drawable.ic_list_block, "Chặn số này", palette.accentCoral) { dialog.dismiss(); actions.block(contact.normalizedNumber) }
        column.addView(rows, matchWrap(22f))

        val scroll = ScrollView(activity).apply {
            isVerticalScrollBarEnabled = false
            clipToPadding = false
            addView(column)
        }
        val bar = GlassActionBar(activity, palette)
            .side(R.drawable.ic_g_back, "Quay lại") { dialog.dismiss() }
            .green(R.drawable.ic_phone_filled, "Gọi") { dialog.dismiss(); actions.call(contact.normalizedNumber, null) }
            .orb(if (contact.isStarred) R.drawable.ic_star_filled else R.drawable.ic_g_star, "", if (palette.isDark) palette.accentAmber else Color.parseColor("#B45309")) {
                actions.toggleStar()
                dialog.dismiss()
            }
        bar.orb.contentDescription = if (contact.isStarred) "Bỏ khỏi Yêu thích" else "Thêm vào Yêu thích"
        if (simCount >= 2) {
            bar.main.setOnLongClickListener {
                dialog.dismiss()
                LiquidGlassBottomSheet.showActions(activity, palette, "Gọi bằng SIM nào?", contact.name, (0 until simCount).map { slot ->
                    LiquidGlassBottomSheet.ActionRow(R.drawable.ic_sim_card, "SIM ${slot + 1}") { actions.call(contact.normalizedNumber, slot) }
                })
                true
            }
        }
        val root = FrameLayout(activity).apply {
            fitsSystemWindows = true
            clipChildren = false
            addView(scroll, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            addView(bar, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM).apply {
                marginStart = dp(14f); marginEnd = dp(14f); bottomMargin = dp(10f)
            })
        }
        UnifiedGlassTokens.attachScreen(root, palette)
        com.example.coloros17dialer.ui.glass.LiquidBehind.page(root)
        dialog.setContentView(root)
        dialog.window?.apply {
            setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            setBackgroundDrawable(ColorDrawable(palette.bgBottom))
            // Nền tràn ra sau thanh trạng thái, biểu tượng hệ thống đổi màu theo nền sáng hay tối
            androidx.core.view.WindowCompat.setDecorFitsSystemWindows(this, false)
            @Suppress("DEPRECATION") run { statusBarColor = android.graphics.Color.TRANSPARENT; navigationBarColor = android.graphics.Color.TRANSPARENT }
            androidx.core.view.WindowCompat.getInsetsController(this, decorView).apply {
                isAppearanceLightStatusBars = !palette.isDark
                isAppearanceLightNavigationBars = !palette.isDark
            }
        }
        dialog.show()
    }
}
