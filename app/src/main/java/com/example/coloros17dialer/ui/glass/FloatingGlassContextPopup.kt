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
import android.widget.ImageView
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
            window?.setDimAmount(if (palette.isDark) 0.34f else 0.12f)
            window?.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            if (android.os.Build.VERSION.SDK_INT >= 31) {
                window?.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
                window?.attributes = window?.attributes?.apply { blurBehindRadius = 20 }
            }
            setCanceledOnTouchOutside(true)
        }

        val rootOverlay = FrameLayout(context).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            setOnClickListener { dialog.dismiss() }
        }

        val popupWidth = minOf(dp(294f), dm.widthPixels - dp(32f))
        val card = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(11f), dp(11f), dp(11f), dp(9f))
            // Opaque backing under the glass so list text behind never
            // bleeds through, regardless of the user's glass opacity setting.
            background = android.graphics.drawable.LayerDrawable(
                arrayOf(
                    android.graphics.drawable.GradientDrawable().apply {
                        cornerRadius = dp(22f).toFloat()
                        setColor(
                            if (palette.isDark) Color.argb(58, 205, 228, 245)
                            else Color.argb(72, 255, 255, 255)
                        )
                    },
                    UnifiedGlassTokens.glassCard(
                        palette = palette,
                        density = d,
                        radiusDp = 22f,
                        tintColor = if (palette.isDark) palette.bgMid else palette.surfaceTop,
                        tintStrength = 0.52f
                    )
                )
            )
            elevation = dp(12f).toFloat()
            isClickable = true
            isFocusable = true
        }

        val headerBox = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(4f), dp(2f), dp(4f), dp(8f))
        }
        headerBox.addView(TextView(context).apply {
            text = title
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(palette.textPrimary)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        })
        if (!subtitle.isNullOrBlank()) {
            headerBox.addView(TextView(context).apply {
                text = subtitle.replace("\n", " · ")
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
                setTextColor(palette.textSecondary)
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                setPadding(0, dp(2f), 0, 0)
            })
        }
        card.addView(headerBox)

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
                    setPadding(dp(3f), dp(8f), dp(3f), dp(7f))
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                        if (idx > 0) marginStart = dp(5f)
                    }
                    background = UnifiedGlassTokens.glassCard(
                        palette = palette,
                        density = d,
                        radiusDp = 14f,
                        tintColor = qa.accentColor,
                        tintStrength = 0.28f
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
                    LinearLayout.LayoutParams(dp(20f), dp(20f)).apply { bottomMargin = dp(3f) }
                )
                btn.addView(TextView(context).apply {
                    text = qa.label
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
                    typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                    setTextColor(palette.textPrimary)
                    gravity = Gravity.CENTER
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                })
                quickRow.addView(btn)
            }
            card.addView(quickRow)
        }

        val dividerColor = if (palette.isDark) Color.argb(46, 255, 255, 255) else Color.argb(32, 15, 23, 42)
        card.addView(View(context).apply {
            setBackgroundColor(dividerColor)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(1f)
            ).apply {
                marginStart = dp(4f)
                marginEnd = dp(4f)
                bottomMargin = dp(3f)
            }
        })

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
                setPadding(dp(8f), dp(8.5f), dp(8f), dp(8.5f))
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
                LinearLayout.LayoutParams(dp(19f), dp(19f)).apply { marginEnd = dp(10f) }
            )
            rowView.addView(TextView(context).apply {
                text = rowItem.title
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                typeface = Typeface.create("sans-serif-medium", if (rowItem.isDestructive) Typeface.BOLD else Typeface.NORMAL)
                setTextColor(if (rowItem.isDestructive) palette.accentCoral else palette.textPrimary)
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            })
            rowsHost.addView(rowView)
        }

        val maxListHeight = (dm.heightPixels * 0.40f).toInt()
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

        val screenH = dm.heightPixels
        val lp = FrameLayout.LayoutParams(popupWidth, FrameLayout.LayoutParams.WRAP_CONTENT)
        var openUpward = false
        if (anchorView != null) {
            val loc = IntArray(2)
            anchorView.getLocationOnScreen(loc)
            val anchorTop = loc[1]
            val anchorBottom = loc[1] + anchorView.height
            val anchorCenterY = (anchorTop + anchorBottom) / 2
            openUpward = anchorCenterY > (screenH * 0.46f)

            lp.gravity = Gravity.CENTER_HORIZONTAL or if (openUpward) Gravity.BOTTOM else Gravity.TOP
            if (openUpward) {
                val safeMinBottom = dp(104f)
                val safeMaxBottom = (screenH - dp(360f)).coerceAtLeast(safeMinBottom)
                lp.bottomMargin = (screenH - anchorTop + dp(8f)).coerceIn(safeMinBottom, safeMaxBottom)
            } else {
                val safeMinTop = dp(68f)
                val safeMaxTop = (screenH - dp(400f)).coerceAtLeast(safeMinTop)
                lp.topMargin = (anchorBottom + dp(8f)).coerceIn(safeMinTop, safeMaxTop)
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
    }
}
