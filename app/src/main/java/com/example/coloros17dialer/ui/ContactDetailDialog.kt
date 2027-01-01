package com.example.coloros17dialer.ui

import android.app.Activity
import android.app.Dialog
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.provider.CallLog
import android.text.format.DateUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.example.coloros17dialer.R
import com.example.coloros17dialer.core.model.ContactItem
import com.example.coloros17dialer.core.model.RecentCallItem
import com.example.coloros17dialer.ui.glass.LiquidGlassBottomSheet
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

        fun card(): LinearLayout = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16f), dp(10f), dp(16f), dp(10f))
            background = UnifiedGlassTokens.glassCard(palette, d, radiusDp = 22f, rimStrength = 0.7f)
        }

        fun roundButton(label: String, description: String, color: Int, onClick: () -> Unit): TextView =
            text(label, 20f, color, true).apply {
                gravity = Gravity.CENTER
                contentDescription = description
                layoutParams = LinearLayout.LayoutParams(dp(46f), dp(46f))
                background = UnifiedGlassTokens.glassCard(palette, d, radiusDp = 23f)
                setOnClickListener { onClick() }
                UnifiedGlassTokens.attachSpringPress(this)
            }

        val column = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16f), dp(10f), dp(16f), dp(28f))
        }

        // Thanh trên: quay lại và ghim yêu thích
        val top = LinearLayout(activity).apply { gravity = Gravity.CENTER_VERTICAL }
        top.addView(roundButton("‹", "Quay lại", palette.textPrimary) { dialog.dismiss() })
        top.addView(View(activity), LinearLayout.LayoutParams(0, 1, 1f))
        top.addView(
            roundButton(
                if (contact.isStarred) "★" else "☆",
                if (contact.isStarred) "Bỏ khỏi Yêu thích" else "Thêm vào Yêu thích",
                palette.accentAmber
            ) {
                actions.toggleStar()
                dialog.dismiss()
            }
        )
        column.addView(top, matchWrap())

        // Ảnh đại diện và tên
        val avatar = text(contact.name.trim().firstOrNull()?.uppercase() ?: "?", 44f, Color.WHITE, true).apply {
            gravity = Gravity.CENTER
            background = UnifiedGlassTokens.glassCard(
                palette, d, radiusDp = 56f,
                tintColor = if (contact.isStarred) palette.accentAmber else palette.accentEmerald,
                tintStrength = 0.45f
            )
        }
        actions.bindPhoto(avatar, contact.photoUri)
        column.addView(
            avatar,
            LinearLayout.LayoutParams(dp(112f), dp(112f)).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                topMargin = dp(4f)
            }
        )
        column.addView(text(contact.name, 27f, palette.textPrimary, true).apply { gravity = Gravity.CENTER }, matchWrap(12f))
        val numbers = listOf(contact) + contact.extraNumbers
        column.addView(
            text(
                if (numbers.size > 1) "${numbers.size} số điện thoại" else contact.phoneNumber,
                13.5f, palette.textSecondary
            ).apply { gravity = Gravity.CENTER },
            matchWrap(2f)
        )

        // Hàng thao tác nhanh
        val actionRow = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
        fun actionTile(iconRes: Int, label: String, tint: Int, onClick: () -> Unit) {
            val tile = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                background = UnifiedGlassTokens.glassCard(palette, d, radiusDp = 20f, tintColor = tint, tintStrength = 0.22f)
                contentDescription = label
                addView(ImageView(activity).apply {
                    setImageResource(iconRes)
                    setColorFilter(tint)
                }, LinearLayout.LayoutParams(dp(22f), dp(22f)))
                addView(
                    text(label, 12f, palette.textPrimary, true).apply {
                        gravity = Gravity.CENTER
                        setPadding(0, dp(6f), 0, 0)
                    },
                    LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
                )
                setOnClickListener {
                    dialog.dismiss()
                    onClick()
                }
            }
            UnifiedGlassTokens.attachSpringPress(tile)
            actionRow.addView(tile, LinearLayout.LayoutParams(0, dp(72f), 1f).apply { marginStart = dp(4f); marginEnd = dp(4f) })
        }
        if (simCount >= 2) {
            actionTile(R.drawable.ic_phone_filled, "SIM 1", palette.accentEmerald) { actions.call(contact.normalizedNumber, 0) }
            actionTile(R.drawable.ic_phone_filled, "SIM 2", palette.accentEmerald) { actions.call(contact.normalizedNumber, 1) }
        } else {
            actionTile(R.drawable.ic_phone_filled, "Gọi", palette.accentEmerald) { actions.call(contact.normalizedNumber, null) }
        }
        actionTile(R.drawable.ic_sms_quick, "SMS", palette.accentAmber) { actions.sms(contact.normalizedNumber) }
        actionTile(R.drawable.ic_zalo_chat, "Zalo", palette.accentCobalt) { actions.zalo(contact.normalizedNumber) }
        column.addView(actionRow, matchWrap(16f))

        // Các số điện thoại
        val numberCard = card()
        for (item in numbers) {
            val row = LinearLayout(activity).apply { gravity = Gravity.CENTER_VERTICAL }
            row.addView(
                text(item.phoneNumber, 16f, palette.textPrimary).apply { setPadding(0, dp(10f), 0, dp(10f)) },
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            )
            val callButton = ImageView(activity).apply {
                setImageResource(R.drawable.ic_phone_filled)
                setColorFilter(palette.accentEmerald)
                setPadding(dp(13f), dp(13f), dp(13f), dp(13f))
                contentDescription = "Gọi ${item.phoneNumber}"
                background = UnifiedGlassTokens.glassCard(palette, d, radiusDp = 23f)
                setOnClickListener {
                    dialog.dismiss()
                    actions.call(item.normalizedNumber, null)
                }
            }
            UnifiedGlassTokens.attachSpringPress(callButton)
            row.addView(callButton, LinearLayout.LayoutParams(dp(46f), dp(46f)))
            numberCard.addView(row, matchWrap())
        }
        column.addView(numberCard, matchWrap(14f))

        // Ghi chú (hiện lại khi người này gọi đến)
        val noteCard = card()
        noteCard.addView(text("Ghi chú", 12.5f, palette.textSecondary, true))
        val saved = actions.loadNote(contact.normalizedNumber)
        val noteTv = text(saved.ifBlank { "Chạm để thêm ghi chú" }, 15f, palette.textPrimary).apply {
            setPadding(0, dp(6f), 0, dp(4f))
        }
        noteCard.addView(noteTv)
        noteCard.setOnClickListener {
            LiquidGlassBottomSheet.showTextInput(
                context = activity,
                palette = palette,
                title = "Ghi chú cho ${contact.name}",
                subtitle = "Ghi chú hiện lại khi người này gọi đến",
                hint = "Ví dụ: hỏi lại lịch giao hàng",
                initialText = actions.loadNote(contact.normalizedNumber)
            ) { value ->
                actions.saveNote(contact.normalizedNumber, value)
                noteTv.text = value.ifBlank { "Chạm để thêm ghi chú" }
            }
        }
        column.addView(noteCard, matchWrap(12f))

        // Lịch sử gần đây
        val historyCard = card()
        historyCard.addView(text("Cuộc gọi gần đây", 12.5f, palette.textSecondary, true))
        if (history.isEmpty()) {
            historyCard.addView(text("Chưa có cuộc gọi", 14f, palette.textPrimary).apply { setPadding(0, dp(8f), 0, dp(4f)) })
        }
        for (call in history.take(8)) {
            val missed = call.callType == CallLog.Calls.MISSED_TYPE
            val kind = when (call.callType) {
                CallLog.Calls.OUTGOING_TYPE -> "↗ Gọi đi"
                CallLog.Calls.MISSED_TYPE -> "↙ Nhỡ"
                CallLog.Calls.REJECTED_TYPE -> "↙ Đã từ chối"
                CallLog.Calls.BLOCKED_TYPE -> "↙ Đã chặn"
                else -> "↙ Gọi đến"
            }
            val whenText = DateUtils.getRelativeTimeSpanString(
                call.timestampMs, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS
            ).toString()
            val length = if (call.durationSec > 0) " · ${call.durationSec / 60}:${(call.durationSec % 60).toString().padStart(2, '0')}" else ""
            historyCard.addView(
                text(
                    "$kind  ·  $whenText$length  ·  ${call.simSlotLabel}",
                    13.5f,
                    if (missed) palette.accentCoral else palette.textPrimary
                ).apply { setPadding(0, dp(9f), 0, dp(3f)) }
            )
        }
        column.addView(historyCard, matchWrap(12f))

        // Sửa và chặn
        fun wideButton(label: String, color: Int, onClick: () -> Unit) {
            val button = text(label, 14.5f, color, true).apply {
                gravity = Gravity.CENTER
                background = UnifiedGlassTokens.glassCard(palette, d, radiusDp = 18f, rimStrength = 0.7f)
                setOnClickListener {
                    dialog.dismiss()
                    onClick()
                }
            }
            UnifiedGlassTokens.attachSpringPress(button)
            column.addView(button, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(48f)).apply { topMargin = dp(12f) })
        }
        wideButton("Sửa tên / số liên hệ", palette.textPrimary) { actions.edit() }
        wideButton("Chặn số này", palette.accentCoral) { actions.block(contact.normalizedNumber) }

        val scroll = ScrollView(activity).apply {
            isVerticalScrollBarEnabled = false
            addView(column)
        }
        val root = FrameLayout(activity).apply {
            background = UnifiedGlassTokens.screenBackdrop(palette)
            fitsSystemWindows = true
            addView(scroll, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        }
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
