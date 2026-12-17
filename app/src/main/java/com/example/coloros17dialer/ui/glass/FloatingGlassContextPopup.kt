package com.example.coloros17dialer.ui.glass

import android.app.Dialog
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.dynamicanimation.animation.DynamicAnimation
import androidx.dynamicanimation.animation.SpringAnimation
import androidx.dynamicanimation.animation.SpringForce

/**
 * 2-tier Floating Liquid Glass Context Menu (v5.3.0):
 * - Tier 1: Horizontal 4-button quick action bar (Gọi, Sao chép, SMS, Chat/Zalo)
 * - Tier 2: Compact vertical management list with subtle dividers & coral destructive row
 * - Auto-flips upward when anchored near the bottom half of the screen to avoid the floating dock
 * - 120Hz Spring Physics scale + fade entrance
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
            window?.setDimAmount(if (palette.isDark) 0.42f else 0.24f)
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

        val popupWidth = minOf(dp(304f), dm.widthPixels - dp(32f))
        val card = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12f), dp(12f), dp(12f), dp(10f))
            background = UnifiedGlassTokens.glassCard(
                palette, d, radiusDp = 22f,
                tintColor = if (palette.isDark) palette.bgMid else palette.surfaceTop,
                tintStrength = if (palette.isDark) 0.28f else 0.16f
            )
            isClickable = true
            isFocusable = true
        }

        // Header (Title + concise subtitle)
        val headerBox = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(4f), dp(2f), dp(4f), dp(10f))
        }
        headerBox.addView(TextView(context).apply {
            text = title
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(palette.textPrimary)
            maxLines = 1
        })
        if (!subtitle.isNullOrBlank()) {
            headerBox.addView(TextView(context).apply {
                text = subtitle
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
                setTextColor(palette.textSecondary)
                maxLines = 2
                setPadding(0, dp(2f), 0, 0)
            })
        }
        card.addView(headerBox)

        // Tier 1: Horizontal quick action buttons
        if (quickActions.isNotEmpty()) {
            val quickRow = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(8f) }
            }
            quickActions.forEachIndexed { idx, qa ->
                val btn = LinearLayout(context).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER
                    setPadding(dp(4f), dp(9f), dp(4f), dp(8f))
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                        if (idx > 0) marginStart = dp(6f)
                    }
                    background = UnifiedGlassTokens.glassCard(
                        palette, d, radiusDp = 15f,
                        tintColor = qa.accentColor,
                        tintStrength = 0.24f
                    )
                    setOnClickListener {
                        dialog.dismiss()
                        qa.onClick()
                    }
                }
                UnifiedGlassTokens.attachSpringPress(btn)
                btn.addView(
                    ImageView(context).apply {
                        setImageResource(qa.iconRes)
                        setColorFilter(qa.accentColor)
                        scaleType = ImageView.ScaleType.FIT_CENTER
                    },
                    LinearLayout.LayoutParams(dp(18f), dp(18f)).apply { bottomMargin = dp(4f) }
                )
                btn.addView(TextView(context).apply {
                    text = qa.label
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
                    typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                    setTextColor(palette.textPrimary)
                    gravity = Gravity.CENTER
                    maxLines = 1
                })
                quickRow.addView(btn)
            }
            card.addView(quickRow)
        }

        // Subtle glass divider
        val dividerColor = if (palette.isDark) Color.argb(38, 255, 255, 255) else Color.argb(26, 15, 23, 42)
        card.addView(View(context).apply {
            setBackgroundColor(dividerColor)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(1f)
            ).apply {
                marginStart = dp(4f)
                marginEnd = dp(4f)
                bottomMargin = dp(4f)
            }
        })

        // Tier 2: Compact vertical management rows (capped safely for small screens)
        val rowsHost = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
        }
        rows.forEachIndexed { idx, rowItem ->
            if (rowItem.isDestructive && idx > 0) {
                rowsHost.addView(View(context).apply {
                    setBackgroundColor(dividerColor)
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        dp(1f)
                    ).apply {
                        topMargin = dp(3f)
                        bottomMargin = dp(3f)
                        marginStart = dp(6f)
                        marginEnd = dp(6f)
                    }
                })
            }
            val rowTint = when {
                rowItem.isDestructive -> palette.accentCoral
                rowItem.accentColor != null -> rowItem.accentColor
                else -> palette.textPrimary
            }
            val rowView = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(8f), dp(9f), dp(8f), dp(9f))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                )
                setOnClickListener {
                    dialog.dismiss()
                    rowItem.onClick()
                }
            }
            UnifiedGlassTokens.attachSpringPress(rowView)
            rowView.addView(
                ImageView(context).apply {
                    setImageResource(rowItem.iconRes)
                    setColorFilter(rowTint)
                    scaleType = ImageView.ScaleType.FIT_CENTER
                },
                LinearLayout.LayoutParams(dp(17f), dp(17f)).apply { marginEnd = dp(11f) }
            )
            rowView.addView(TextView(context).apply {
                text = rowItem.title
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
                typeface = Typeface.create("sans-serif-medium", if (rowItem.isDestructive) Typeface.BOLD else Typeface.NORMAL)
                setTextColor(rowTint)
                maxLines = 1
            })
            rowsHost.addView(rowView)
        }

        val maxListHeight = (dm.heightPixels * 0.44f).toInt()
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

        // Compute anchor position & auto-flip upward if anchor is in the lower half
        val screenH = dm.heightPixels
        val lp = FrameLayout.LayoutParams(popupWidth, FrameLayout.LayoutParams.WRAP_CONTENT)
        var openUpward = false
        if (anchorView != null) {
            val loc = IntArray(2)
            anchorView.getLocationOnScreen(loc)
            val anchorTop = loc[1]
            val anchorBottom = loc[1] + anchorView.height
            val anchorCenterY = (anchorTop + anchorBottom) / 2
            openUpward = anchorCenterY > (screenH * 0.50f)

            lp.gravity = Gravity.CENTER_HORIZONTAL or if (openUpward) Gravity.BOTTOM else Gravity.TOP
            if (openUpward) {
                val desiredBottom = (screenH - anchorTop + dp(8f)).coerceIn(dp(92f), screenH - dp(120f))
                lp.bottomMargin = desiredBottom
            } else {
                val desiredTop = (anchorBottom + dp(8f)).coerceIn(dp(56f), screenH - dp(260f))
                lp.topMargin = desiredTop
            }
        } else {
            lp.gravity = Gravity.CENTER
        }

        rootOverlay.addView(card, lp)
        dialog.setContentView(rootOverlay)
        dialog.window?.setLayout(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        )

        card.alpha = 0f
        card.scaleX = 0.86f
        card.scaleY = 0.86f
        card.post {
            card.pivotX = card.width * 0.5f
            card.pivotY = if (openUpward) card.height.toFloat() else 0f
            card.animate().alpha(1f).setDuration(140L).start()
            SpringAnimation(card, DynamicAnimation.SCALE_X, 1f).apply {
                spring = SpringForce(1f).setStiffness(UnifiedGlassTokens.SPRING_STIFFNESS_UI).setDampingRatio(0.80f)
                start()
            }
            SpringAnimation(card, DynamicAnimation.SCALE_Y, 1f).apply {
                spring = SpringForce(1f).setStiffness(UnifiedGlassTokens.SPRING_STIFFNESS_UI).setDampingRatio(0.80f)
                start()
            }
        }
        dialog.show()
    }
}
