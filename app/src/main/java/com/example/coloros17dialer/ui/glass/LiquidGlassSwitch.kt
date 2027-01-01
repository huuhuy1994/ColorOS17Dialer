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
 * Công tắc kính lỏng: núm dạng viên thuốc. Khi chạm, núm nở ra và trong dần như giọt kính trên dock, thả tay thì đặc lại.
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

    /** Màu rãnh khi tắt, đổi theo nền sáng hoặc tối. */
    private val offColor: Int
        get() = if (UnifiedGlassTokens.darkNow) 0xFF5A6672.toInt() else 0xFFB4C0CF.toInt()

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
    private val thumbRect = RectF()
    private val thumbRim = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val press = LiquidSpring(520f, 0.62f)
    private var lastFrame = 0L
    private var animating = false
    private val frame = object : Runnable {
        override fun run() {
            val now = System.nanoTime()
            press.step(if (lastFrame == 0L) 0.008f else ((now - lastFrame) / 1e9f).coerceIn(0.001f, 0.034f))
            lastFrame = now
            invalidate()
            if (press.target == 0f && press.resting(0.002f)) { press.snap(0f); animating = false; lastFrame = 0L }
            else postOnAnimation(this)
        }
    }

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

    override fun setPressed(pressed: Boolean) {
        super.setPressed(pressed)
        if (LiquidEnv.reduceMotion) return
        press.target = if (pressed) 1f else 0f
        if (!animating) { animating = true; postOnAnimation(frame) }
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
        removeCallbacks(frame)
        animating = false; lastFrame = 0L; press.snap(0f)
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

        val dark = Color.luminance(offColor) < 0.5f
        trackPaint.shader = LinearGradient(
            0f, 0f, 0f, h,
            LiquidStyle.mix(offColor, 0xFF25D89B.toInt(), thumbPos).let { LiquidStyle.alpha(it, 0.62f + 0.38f * thumbPos) },
            LiquidStyle.mix(offColor, 0xFF10B17C.toInt(), thumbPos).let { LiquidStyle.alpha(it, 0.50f + 0.50f * thumbPos) },
            Shader.TileMode.CLAMP
        )
        canvas.drawRoundRect(trackRect, r, r, trackPaint)
        rimPaint.shader = LinearGradient(
            0f, 0f, w, h,
            intArrayOf(Color.argb(if (dark) 120 else 200, 255, 255, 255), Color.argb(18, 255, 255, 255), Color.argb(70, 255, 255, 255)),
            floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP
        )
        canvas.drawRoundRect(trackRect, r, r, rimPaint)

        val p = press.value
        val pad = 3f * d
        val thumbH = (h - pad * 2f) + (pad * 2f - 0.6f * d) * p.coerceIn(0f, 1f)
        val thumbW = 26f * d + 6f * d * p
        val minCx = pad + 13f * d
        val maxCx = w - pad - 13f * d
        val cx = (minCx + (maxCx - minCx) * thumbPos).coerceIn(thumbW / 2 + 0.3f * d, w - thumbW / 2 - 0.3f * d)
        val cy = h * 0.5f
        thumbRect.set(cx - thumbW / 2, cy - thumbH / 2, cx + thumbW / 2, cy + thumbH / 2)
        val tr = thumbH / 2
        val solid = 1f - 0.72f * p.coerceIn(0f, 1f)
        if (p < 0.6f) {
            thumbShadowPaint.alpha = (58 * (1f - p.coerceIn(0f, 0.6f) / 0.6f)).toInt()
            thumbRect.offset(0f, d); canvas.drawRoundRect(thumbRect, tr, tr, thumbShadowPaint); thumbRect.offset(0f, -d)
        }
        thumbPaint.color = Color.argb((255 * solid).toInt(), 255, 255, 255)
        canvas.drawRoundRect(thumbRect, tr, tr, thumbPaint)
        if (p > 0.02f) {
            thumbRim.strokeWidth = 1.1f * d
            thumbRim.shader = LinearGradient(
                thumbRect.left, thumbRect.top, thumbRect.right, thumbRect.bottom,
                intArrayOf(Color.argb((235 * p.coerceIn(0f, 1f)).toInt(), 255, 255, 255), Color.argb((50 * p.coerceIn(0f, 1f)).toInt(), 255, 255, 255), Color.argb((190 * p.coerceIn(0f, 1f)).toInt(), 255, 255, 255)),
                floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP
            )
            thumbRect.inset(0.55f * d, 0.55f * d)
            canvas.drawRoundRect(thumbRect, tr, tr, thumbRim)
        }
    }
}
