package com.example.coloros17dialer.ui.glass

import android.content.Context
import android.graphics.Canvas
import android.graphics.Typeface
import android.util.TypedValue
import android.view.Gravity
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.dynamicanimation.animation.FloatValueHolder
import androidx.dynamicanimation.animation.SpringAnimation
import androidx.dynamicanimation.animation.SpringForce

/**
 * 120Hz Liquid Morphing Bottom Navigation Capsule.
 * A single luminous Liquid Glass active pill glides smoothly between tabs using Spring Physics
 * (stiffness 260, damping 0.80) and smoothly adapts its geometry as the dock expands/centers.
 */
class FloatingGlassDockView(
    context: Context,
    private val palette: UnifiedGlassTokens.Palette,
    tabs: List<Pair<Int, String>>,
    initialTab: Int = 0,
    private val onTabReselected: ((Int) -> Unit)? = null,
    private val onTabSelected: (Int) -> Unit
) : FrameLayout(context) {

    private val d = resources.displayMetrics.density
    private val tabCount = tabs.size.coerceAtLeast(1)
    private var selectedIndex = initialTab.coerceIn(0, tabCount - 1)
    private var indicatorPos = selectedIndex.toFloat()
    private var glideAnim: SpringAnimation? = null

    private val indicatorDrawable = UnifiedGlassTokens.glassCard(
        palette = palette,
        density = d,
        radiusDp = 22f,
        tintColor = palette.accentEmerald,
        tintStrength = 0.24f
    )

    private val icons = mutableListOf<ImageView>()
    private val labels = mutableListOf<TextView>()

    init {
        setWillNotDraw(false)
        background = UnifiedGlassTokens.glassCard(palette, d, radiusDp = 28f, isCapsuleDock = true)
        elevation = 10f * d
        val padH = (6f * d).toInt()
        val padV = (5f * d).toInt()
        setPadding(padH, padV, padH, padV)

        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)
        }

        tabs.forEachIndexed { idx, (iconRes, title) ->
            val box = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f)
                setOnClickListener {
                    if (selectedIndex != idx) {
                        selectTab(idx, animate = true)
                        onTabSelected(idx)
                    } else {
                        onTabReselected?.invoke(idx)
                    }
                }
            }
            val iv = ImageView(context).apply {
                setImageResource(iconRes)
                scaleType = ImageView.ScaleType.FIT_CENTER
                layoutParams = LinearLayout.LayoutParams((20f * d).toInt(), (20f * d).toInt())
            }
            val tv = TextView(context).apply {
                text = title
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                gravity = Gravity.CENTER
                setPadding(0, (3f * d).toInt(), 0, 0)
            }
            box.addView(iv)
            box.addView(tv)
            icons.add(iv)
            labels.add(tv)
            row.addView(box)
        }

        addView(row)
        refreshColors()
    }

    fun selectTab(index: Int, animate: Boolean = true) {
        val target = index.coerceIn(0, tabCount - 1)
        selectedIndex = target
        refreshColors()
        if (!animate) {
            glideAnim?.cancel()
            indicatorPos = target.toFloat()
            invalidate()
            return
        }
        glideAnim?.cancel()
        val holder = FloatValueHolder(indicatorPos * 100f)
        glideAnim = SpringAnimation(holder).apply {
            spring = SpringForce(target * 100f).apply {
                stiffness = 260f
                dampingRatio = 0.80f
            }
            addUpdateListener { _, v, _ ->
                indicatorPos = v / 100f
                invalidate()
            }
            start()
        }
    }

    private fun refreshColors() {
        icons.forEachIndexed { idx, iv ->
            val active = idx == selectedIndex
            iv.setColorFilter(if (active) palette.textPrimary else palette.textMuted)
            labels[idx].setTextColor(if (active) palette.textPrimary else palette.textMuted)
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val innerW = (width - paddingLeft - paddingRight).toFloat().coerceAtLeast(1f)
        val tabW = innerW / tabCount
        val left = (paddingLeft + indicatorPos * tabW).toInt()
        val right = (left + tabW).toInt()
        indicatorDrawable.setBounds(left, paddingTop, right, height - paddingBottom)
        indicatorDrawable.draw(canvas)
    }

    override fun onDetachedFromWindow() {
        glideAnim?.cancel()
        super.onDetachedFromWindow()
    }
}
