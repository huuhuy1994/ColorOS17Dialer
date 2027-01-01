package com.example.coloros17dialer.ui.glass

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.view.MotionEvent
import android.view.View
import kotlin.math.roundToInt

/**
 * Thanh trượt kính lỏng: núm dạng viên thuốc, khi kéo thì nở ra và trong suốt để nhìn thấy rãnh màu bên dưới, như giọt kính trên dock.
 */
class LiquidGlassSlider(
    context: Context,
    private val palette: UnifiedGlassTokens.Palette,
    private val minValue: Int,
    private val maxValue: Int,
    initialValue: Int,
    private val onProgressChanged: (Int) -> Unit,
    private val onTrackingStopped: (Int) -> Unit
) : View(context) {

    var value: Int = initialValue.coerceIn(minValue, maxValue)
        set(v) {
            val clamped = v.coerceIn(minValue, maxValue)
            if (field != clamped) {
                field = clamped
                invalidate()
            }
        }

    private val d = resources.displayMetrics.density
    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val trackRimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1f * d
    }
    private val activePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(75, 0, 0, 0)
    }
    private val thumbPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
    }
    private val thumbRimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.1f * d
        color = Color.argb(140, 190, 220, 255)
    }

    private val trackRect = RectF()
    private val activeRect = RectF()
    private var isDragging = false
        set(v) { field = v; press.target = if (v) 1f else 0f; if (LiquidEnv.reduceMotion) press.snap(press.target) else if (!animating) { animating = true; postOnAnimation(frame) } }
    private val thumbRect = RectF()
    private val press = LiquidSpring(520f, 0.62f)
    private var lastFrame = 0L
    private var animating = false
    private val frame = object : Runnable {
        override fun run() {
            val now = System.nanoTime()
            press.step(if (lastFrame == 0L) 0.008f else ((now - lastFrame) / 1e9f).coerceIn(0.001f, 0.034f))
            lastFrame = now
            invalidate()
            if (press.resting(0.002f)) { press.snap(press.target); animating = false; lastFrame = 0L } else postOnAnimation(this)
        }
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(frame)
        animating = false; lastFrame = 0L
        super.onDetachedFromWindow()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        setMeasuredDimension(w, (34f * d).toInt())
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat().coerceAtLeast(1f)
        val h = height.toFloat()
        val cy = h * 0.5f
        val padX = 13f * d
        val trackH = 6f * d
        val trackR = trackH * 0.5f

        val left = padX
        val right = (w - padX).coerceAtLeast(left + 1f)
        val frac = ((value - minValue).toFloat() / (maxValue - minValue).coerceAtLeast(1)).coerceIn(0f, 1f)
        val thumbCx = left + (right - left) * frac

        trackRect.set(left, cy - trackR, right, cy + trackR)
        trackPaint.color = if (palette.isDark) Color.argb(150, 38, 49, 68) else Color.argb(130, 185, 200, 224)
        canvas.drawRoundRect(trackRect, trackR, trackR, trackPaint)
        trackRimPaint.color = palette.bottomRimSoft
        canvas.drawRoundRect(trackRect, trackR, trackR, trackRimPaint)

        activeRect.set(left, cy - trackR, thumbCx.coerceAtLeast(left + trackH), cy + trackR)
        activePaint.shader = LinearGradient(
            left, cy, right, cy,
            palette.accentCobalt, Color.parseColor("#60A5FA"),
            Shader.TileMode.CLAMP
        )
        canvas.drawRoundRect(activeRect, trackR, trackR, activePaint)

        val p = press.value.coerceIn(0f, 1.15f)
        val tw = (26f + 12f * p) * d / 2
        val th = (18f + 11f * p) * d / 2
        val x = thumbCx.coerceIn(tw, (w - tw).coerceAtLeast(tw))
        thumbRect.set(x - tw, cy - th, x + tw, cy + th)
        if (p < 0.9f) {
            shadowPaint.alpha = (70 * (1f - p.coerceAtMost(1f))).toInt()
            thumbRect.offset(0f, 1.3f * d); canvas.drawRoundRect(thumbRect, th, th, shadowPaint); thumbRect.offset(0f, -1.3f * d)
        }
        thumbPaint.color = Color.argb((255 * (1f - 0.80f * p.coerceAtMost(1f))).toInt(), 255, 255, 255)
        canvas.drawRoundRect(thumbRect, th, th, thumbPaint)
        val q = p.coerceAtMost(1f)
        thumbRimPaint.shader = LinearGradient(
            thumbRect.left, thumbRect.top, thumbRect.right, thumbRect.bottom,
            intArrayOf(Color.argb((60 + 185 * q).toInt(), 255, 255, 255), Color.argb((40 + 20 * q).toInt(), 190, 210, 235), Color.argb((60 + 140 * q).toInt(), 255, 255, 255)),
            floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP
        )
        thumbRect.inset(0.55f * d, 0.55f * d)
        canvas.drawRoundRect(thumbRect, th, th, thumbRimPaint)
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        val padX = 13f * d
        val usableW = (width.toFloat() - padX * 2f).coerceAtLeast(1f)

        fun updateFromX(x: Float) {
            val frac = ((x - padX) / usableW).coerceIn(0f, 1f)
            val next = (minValue + frac * (maxValue - minValue)).roundToInt().coerceIn(minValue, maxValue)
            if (next != value) {
                value = next
                onProgressChanged(value)
            }
        }

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                isDragging = true
                updateFromX(event.x)
                invalidate()
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                updateFromX(event.x)
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                parent?.requestDisallowInterceptTouchEvent(false)
                isDragging = false
                invalidate()
                onTrackingStopped(value)
                return true
            }
        }
        return super.onTouchEvent(event)
    }
}
