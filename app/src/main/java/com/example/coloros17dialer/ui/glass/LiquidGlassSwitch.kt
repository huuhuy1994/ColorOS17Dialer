package com.example.coloros17dialer.ui.glass

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.util.AttributeSet
import android.view.View
import androidx.dynamicanimation.animation.FloatValueHolder
import androidx.dynamicanimation.animation.SpringAnimation
import androidx.dynamicanimation.animation.SpringForce

/**
 * 120Hz Spring-Physics Liquid Glass Switch (Emerald/Cobalt active glow + elastic thumb).
 */
class LiquidGlassSwitch @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    var isChecked: Boolean = false
        set(value) {
            if (field == value) return
            field = value
            springThumbTo(if (value) 100f else 0f)
        }

    var onCheckedChanged: ((Boolean) -> Unit)? = null

    private var thumbPos = 0f // 0f..1f
    private var springAnim: SpringAnimation? = null

    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = resources.displayMetrics.density * 1.1f
    }
    private val thumbShadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(72, 0, 0, 0)
    }
    private val thumbPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
    }
    private val trackRect = RectF()

    init {
        isClickable = true
        setOnClickListener {
            isChecked = !isChecked
            onCheckedChanged?.invoke(isChecked)
        }
    }

    fun setCheckedImmediate(checked: Boolean) {
        springAnim?.cancel()
        isChecked = checked
        thumbPos = if (checked) 1f else 0f
        invalidate()
    }

    private fun springThumbTo(target100: Float) {
        springAnim?.cancel()
        val holder = FloatValueHolder(thumbPos * 100f)
        springAnim = SpringAnimation(holder).apply {
            spring = SpringForce(target100).apply {
                stiffness = 380f
                dampingRatio = 0.78f
            }
            addUpdateListener { _, v, _ ->
                thumbPos = (v / 100f).coerceIn(0f, 1f)
                invalidate()
            }
            start()
        }
    }

    override fun onDetachedFromWindow() {
        springAnim?.cancel()
        super.onDetachedFromWindow()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val d = resources.displayMetrics.density
        setMeasuredDimension((50f * d).toInt(), (28f * d).toInt())
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        val r = h * 0.5f
        val d = resources.displayMetrics.density

        trackRect.set(d * 0.6f, d * 0.6f, w - d * 0.6f, h - d * 0.6f)

        val offTop = Color.argb(190, 44, 58, 76)
        val offBot = Color.argb(190, 26, 36, 48)
        val onTop = Color.parseColor("#25E0A0")
        val onBot = Color.parseColor("#0EA571")

        val topCol = UnifiedGlassTokens.blendColor(offTop, onTop, thumbPos)
        val botCol = UnifiedGlassTokens.blendColor(offBot, onBot, thumbPos)

        trackPaint.shader = LinearGradient(0f, 0f, 0f, h, topCol, botCol, Shader.TileMode.CLAMP)
        canvas.drawRoundRect(trackRect, r, r, trackPaint)

        rimPaint.color = Color.argb((75 + thumbPos * 85).toInt(), 210, 242, 238)
        canvas.drawRoundRect(trackRect, r, r, rimPaint)

        val pad = 3.2f * d
        val thumbR = (h - pad * 2f) * 0.5f
        val minCx = pad + thumbR
        val maxCx = w - pad - thumbR
        val cx = minCx + (maxCx - minCx) * thumbPos
        val cy = h * 0.5f

        canvas.drawCircle(cx, cy + d * 1.1f, thumbR, thumbShadowPaint)
        canvas.drawCircle(cx, cy, thumbR, thumbPaint)
    }
}
