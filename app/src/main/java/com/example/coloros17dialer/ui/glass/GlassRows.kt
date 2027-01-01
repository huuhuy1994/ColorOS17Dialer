package com.example.coloros17dialer.ui.glass

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.StateListDrawable
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

/** Danh sách lệnh trong một tấm kính: mỗi hàng có hình trong vòng tròn, chữ, và có thể thêm dòng phụ hoặc nút bên phải. */
@SuppressLint("ViewConstructor")
class GlassRows(context: Context, private val palette: UnifiedGlassTokens.Palette, radiusDp: Float = 28f) : LinearLayout(context) {
    private val d = resources.displayMetrics.density
    private val accent = if (palette.isDark) palette.accentEmerald else palette.accentEmeraldDeep

    init {
        orientation = VERTICAL
        background = UnifiedGlassTokens.glassCard(palette, d, radiusDp = radiusDp)
        clipToOutline = true
        setPadding(0, dp(3f), 0, dp(3f))
    }

    /** @param tint màu riêng của hàng; đỏ thì chữ cũng đỏ vì đó là lệnh xóa hoặc chặn. */
    fun add(icon: Int, title: String, tint: Int? = null, note: String? = null, trailing: View? = null, onClick: (() -> Unit)?): TextView {
        if (childCount > 0) addView(View(context).apply {
            setBackgroundColor(if (palette.isDark) Color.argb(30, 255, 255, 255) else Color.argb(26, 20, 40, 70))
        }, LayoutParams(LayoutParams.MATCH_PARENT, (0.8f * d).toInt().coerceAtLeast(1)).apply { marginStart = dp(67f); marginEnd = dp(16f) })
        val danger = tint == palette.accentCoral
        val ink = if (danger) (if (palette.isDark) 0xFFFF9C98.toInt() else 0xFFB3201B.toInt()) else accent
        val titleTv = TextView(context).apply {
            text = title
            setCappedTextSize(16f)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setTextColor(if (danger) ink else palette.textPrimary)
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
        }
        val noteTv = TextView(context).apply {
            text = note.orEmpty()
            setCappedTextSize(13.5f)
            setTextColor(palette.textSecondary)
            maxLines = 2
            visibility = if (note.isNullOrEmpty()) View.GONE else View.VISIBLE
        }
        val row = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(58f)
            setPadding(dp(14f), dp(8f), dp(12f), dp(8f))
            addView(FrameLayout(context).apply {
                background = avatarGlass(palette, d, 20f, if (danger) palette.accentCoral else palette.accentEmerald)
                addView(ImageView(context).apply {
                    setImageResource(icon)
                    setColorFilter(ink)
                    scaleType = ImageView.ScaleType.FIT_CENTER
                }, FrameLayout.LayoutParams(dp(20f), dp(20f), Gravity.CENTER))
            }, LayoutParams(dp(40f), dp(40f)).apply { marginEnd = dp(13f) })
            addView(LinearLayout(context).apply {
                orientation = VERTICAL
                addView(titleTv)
                addView(noteTv)
            }, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
            trailing?.let { addView(it) }
            if (onClick != null) {
                background = StateListDrawable().apply {
                    setExitFadeDuration(160)
                    addState(intArrayOf(android.R.attr.state_pressed), ColorDrawable(if (palette.isDark) Color.argb(34, 255, 255, 255) else Color.argb(90, 255, 255, 255)))
                    addState(intArrayOf(), ColorDrawable(Color.TRANSPARENT))
                }
                setOnClickListener { onClick() }
            }
        }
        addView(row, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        titleTv.tag = noteTv
        return titleTv
    }

    private fun dp(v: Float) = (v * d).toInt()
}
