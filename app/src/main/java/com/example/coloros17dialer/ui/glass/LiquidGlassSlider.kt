package com.example.coloros17dialer.ui.glass

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.view.MotionEvent
import android.view.View
import kotlin.math.roundToInt

/**
 * Custom ColorOS 17 + iOS 27 Liquid Glass Slider:
 * - Translucent smoked slate glass track with crisp hairline specular rim
 * - Luminous Cobalt-Blue active fill bar
 * - Floating frosted-white circular glass thumb with subtle glow & drop shadow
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
    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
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

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        setMeasuredDimension(w, (34f * d).toInt())
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat().coerceAtLeast(1f)
        val h = height.toFloat()
        val cy = h * 0.5f
        val thumbR = (if (isDragging) 11.5f else 10f) * d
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

        glowPaint.shader = RadialGradient(
            thumbCx, cy, thumbR * 1.9f,
            Color.argb(if (isDragging) 110 else 65, 59, 130, 246),
            Color.TRANSPARENT,
            Shader.TileMode.CLAMP
        )
        canvas.drawCircle(thumbCx, cy, thumbR * 1.9f, glowPaint)
        canvas.drawCircle(thumbCx, cy + 1.4f * d, thumbR, shadowPaint)
        canvas.drawCircle(thumbCx, cy, thumbR, thumbPaint)
        canvas.drawCircle(thumbCx, cy, thumbR - 0.5f * d, thumbRimPaint)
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
