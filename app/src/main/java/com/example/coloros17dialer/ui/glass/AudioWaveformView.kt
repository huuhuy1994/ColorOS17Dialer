package com.example.coloros17dialer.ui.glass

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.view.Choreographer
import android.view.View
import kotlin.math.sin

/**
 * 120Hz Choreographer-synced HD Voice audio waveform flanking the active call timer inside
 * the top Dynamic Liquid Glass Capsule.
 */
class AudioWaveformView(
    context: Context,
    private var barColor: Int = Color.parseColor("#1ED396"),
    private val phaseOffset: Float = 0f
) : View(context), Choreographer.FrameCallback {

    private val d = resources.displayMetrics.density
    private val barPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = barColor
        strokeCap = Paint.Cap.ROUND
        strokeWidth = 2.0f * d
    }

    private var phase = phaseOffset
    private var animating = false
    private var lastFrameNanos = 0L

    fun setWaveColor(color: Int) {
        barColor = color
        barPaint.color = color
        invalidate()
    }

    fun startAnimating() {
        if (animating) return
        animating = true
        lastFrameNanos = 0L
        Choreographer.getInstance().postFrameCallback(this)
    }

    fun stopAnimating() {
        if (!animating) return
        animating = false
        Choreographer.getInstance().removeFrameCallback(this)
    }

    override fun doFrame(frameTimeNanos: Long) {
        if (!animating) return
        if (lastFrameNanos != 0L) {
            val dtSec = ((frameTimeNanos - lastFrameNanos) / 1_000_000_000f).coerceIn(0f, 0.05f)
            phase += dtSec * 5.2f
        }
        lastFrameNanos = frameTimeNanos
        invalidate()
        Choreographer.getInstance().postFrameCallback(this)
    }

    override fun onDetachedFromWindow() {
        stopAnimating()
        super.onDetachedFromWindow()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension((30f * d).toInt(), (18f * d).toInt())
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        val cy = h * 0.5f
        val count = 5
        val spacing = w / (count + 1)
        val baseWeights = floatArrayOf(0.38f, 0.72f, 1.0f, 0.72f, 0.38f)

        for (i in 0 until count) {
            val x = spacing * (i + 1)
            val wave = 0.42f + 0.58f * ((sin(phase + i * 0.95f) + 1f) * 0.5f)
            val halfH = (h * 0.44f) * baseWeights[i] * wave
            barPaint.alpha = (155 + (wave * 95f).toInt()).coerceIn(120, 255)
            canvas.drawLine(x, cy - halfH, x, cy + halfH, barPaint)
        }
    }
}
