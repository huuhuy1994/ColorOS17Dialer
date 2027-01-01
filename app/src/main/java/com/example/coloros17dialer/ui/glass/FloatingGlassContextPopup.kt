package com.example.coloros17dialer.ui.glass

import android.app.Dialog
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.dynamicanimation.animation.DynamicAnimation
import androidx.dynamicanimation.animation.SpringAnimation
import androidx.dynamicanimation.animation.SpringForce

/**
 * 2-tier Floating Liquid Glass Context Menu (v5.3.3):
 * - Uses UnifiedGlassTokens.glassCard(...) directly so appearance matches the entire app
 * - Tier 1: 4 quick action glass pills (Gọi, Sao chép, SMS, Chat)
 * - Tier 2: Compact single-line pruned rows with divider before destructive action
 */
object FloatingGlassContextPopup {

    data class QuickAction(
        val iconRes: Int,
        val label: String,
        val accentColor: Int,
        val onClick: () -> Unit
    )

    data class MenuRow(
        val iconRes: Int,
        val title: String,
        val accentColor: Int? = null,
        val isDestructive: Boolean = false,
        val onClick: () -> Unit
    )

    fun show(
        context: Context,
        palette: UnifiedGlassTokens.Palette,
        anchorView: View?,
        title: String,
        subtitle: String? = null,
        quickActions: List<QuickAction>,
        rows: List<MenuRow>
    ) {
        val dm = context.resources.displayMetrics
        val d = dm.density
        fun dp(v: Float) = (v * d).toInt()

        val dialog = Dialog(context).apply {
            requestWindowFeature(Window.FEATURE_NO_TITLE)
            window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            window?.setDimAmount(if (palette.isDark) 0.30f else 0.12f)
            window?.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            setCanceledOnTouchOutside(true)
        }

        val rootOverlay = FrameLayout(context).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            setOnClickListener { dialog.dismiss() }
        }

        val card = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12f), dp(20f), dp(12f), dp(12f))
            background = UnifiedGlassTokens.sheetSurface(palette, d, radiusDp = 38f)
            clipChildren = false
            isClickable = true
            isFocusable = true
        }

        val head = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(10f), 0, dp(10f), dp(18f))
        }
        if (quickActions.isNotEmpty()) head.addView(
            letterAvatar(context, palette, title, 50f), LinearLayout.LayoutParams(dp(50f), dp(50f)).apply { marginEnd = dp(14f) }
        )
        val names = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        names.addView(TextView(context).apply {
            text = title
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(palette.textPrimary)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        })
        if (!subtitle.isNullOrBlank()) names.addView(TextView(context).apply {
            text = subtitle.replace("\n", " · ")
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            setTextColor(palette.textSecondary)
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
            setPadding(0, dp(2f), 0, 0)
        })
        head.addView(names, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        card.addView(head)

        if (quickActions.isNotEmpty()) {
            val quickRow = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; clipChildren = false }
            val ink = if (palette.isDark) palette.accentEmerald else palette.accentEmeraldDeep
            quickActions.forEach { qa ->
                quickRow.addView(RoundGlassAction(context, palette, qa.iconRes, qa.label, ink) {
                    dialog.dismiss()
                    qa.onClick()
                }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            }
            card.addView(quickRow, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(18f) })
        }

        val rowsHost = GlassRows(context, palette)
        rows.forEach { item ->
            rowsHost.add(item.iconRes, item.title, if (item.isDestructive) palette.accentCoral else null) {
                dialog.dismiss()
                item.onClick()
            }
        }

        val maxListHeight = (dm.heightPixels * 0.52f).toInt()
        val scrollWrap = object : ScrollView(context) {
            override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
                super.onMeasure(
                    widthMeasureSpec,
                    MeasureSpec.makeMeasureSpec(maxListHeight, MeasureSpec.AT_MOST)
                )
            }
        }.apply {
            isVerticalScrollBarEnabled = false
            addView(rowsHost)
        }
        card.addView(scrollWrap)

        val lp = FrameLayout.LayoutParams(minOf(dp(420f), dm.widthPixels - dp(24f)), FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER)
        // Nở ra từ phía hàng vừa nhấn
        val openUpward = anchorView?.let { a -> IntArray(2).also { a.getLocationOnScreen(it) }[1] + a.height / 2 > dm.heightPixels / 2 } == true

        rootOverlay.addView(card, lp)
        dialog.setContentView(rootOverlay)
        dialog.window?.setLayout(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        )

        card.alpha = 0f
        card.scaleX = 0.88f
        card.scaleY = 0.88f
        card.post {
            card.pivotX = card.width * 0.5f
            card.pivotY = if (openUpward) card.height.toFloat() else 0f
            card.animate().alpha(1f).setDuration(130L).start()
            SpringAnimation(card, DynamicAnimation.SCALE_X, 1f).apply {
                spring = SpringForce(1f).setStiffness(UnifiedGlassTokens.SPRING_STIFFNESS_UI).setDampingRatio(0.82f)
                start()
            }
            SpringAnimation(card, DynamicAnimation.SCALE_Y, 1f).apply {
                spring = SpringForce(1f).setStiffness(UnifiedGlassTokens.SPRING_STIFFNESS_UI).setDampingRatio(0.82f)
                start()
            }
        }
        dialog.show()
        LiquidBehind.blur(dialog)
    }
}
