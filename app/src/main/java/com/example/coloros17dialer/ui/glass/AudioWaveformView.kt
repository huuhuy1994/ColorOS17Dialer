package com.example.coloros17dialer.ui.glass

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.os.Handler
import android.os.Looper
import android.view.View
import kotlin.math.sin

/**
 * Sleek animated HD Voice audio waveform flanking the active call timer inside the top
 * Dynamic Liquid Glass Capsule (matching the right phone of the approved ColorOS 17 mockup).
 */
class AudioWaveformView(
    context: Context,
    private val barColor: Int = Color.parseColor("#60A5FA"),
    private val phaseOffset: Float = 0f
) : View(context) {

    private val d = resources.displayMetrics.density
    private val barPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = barColor
        strokeCap = Paint.Cap.ROUND
        strokeWidth = 2.0f * d
    }

    private var phase = phaseOffset
    private var animating = false
    private val handler = Handler(Looper.getMainLooper())
    private val tick = object : Runnable {
        override fun run() {
            if (!animating) return
            phase += 0.28f
            invalidate()
            handler.postDelayed(this, 60L)
        }
    }

    fun startAnimating() {
        if (animating) return
        animating = true
        handler.post(tick)
    }

    fun stopAnimating() {
        animating = false
        handler.removeCallbacks(tick)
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
            val wave = 0.45f + 0.55f * ((sin(phase + i * 0.95f) + 1f) * 0.5f)
            val halfH = (h * 0.44f) * baseWeights[i] * wave
            barPaint.alpha = (155 + (wave * 95f).toInt()).coerceIn(120, 255)
            canvas.drawLine(x, cy - halfH, x, cy + halfH, barPaint)
        }
    }
}
