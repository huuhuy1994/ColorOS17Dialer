package com.example.coloros17dialer.ui.glass

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import android.view.Choreographer
import android.view.View
import kotlin.math.PI
import kotlin.math.sin

/**
 * 120Hz Choreographer-synced Full-Width Glowing Dual-Ribbon Audio Wave Visualizer
 * (matching the approved ColorOS 17 Active In-Call mockup).
 * Zero per-frame allocations: reuses 3 pre-allocated Path objects for locked 120fps!
 */
class LiveAudioRibbonWaveView(
    context: Context,
    initialAccent: Int = Color.parseColor("#1ED396")
) : View(context), Choreographer.FrameCallback {

    private val d = resources.displayMetrics.density
    private var accentColor = initialAccent

    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 6.5f * d
        strokeCap = Paint.Cap.ROUND
    }
    private val mainWavePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2.0f * d
        strokeCap = Paint.Cap.ROUND
    }
    private val secondaryWavePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.4f * d
        strokeCap = Paint.Cap.ROUND
    }
    private val ribbonFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    private val path1 = Path()
    private val path2 = Path()
    private val path3 = Path()
    private val fillPath = Path()

    private var phase = 0f
    private var lastNanos = 0L
    private var animating = false

    fun setAccentColor(color: Int) {
        accentColor = color
        rebuildShaders(width)
        invalidate()
    }

    fun startAnimating() {
        if (animating) return
        animating = true
        lastNanos = 0L
        Choreographer.getInstance().postFrameCallback(this)
    }

    fun stopAnimating() {
        if (!animating) return
        animating = false
        Choreographer.getInstance().removeFrameCallback(this)
    }

    override fun doFrame(frameTimeNanos: Long) {
        if (!animating) return
        if (lastNanos != 0L) {
            val dt = ((frameTimeNanos - lastNanos) / 1_000_000_000f).coerceIn(0f, 0.05f)
            phase += dt * 3.6f
        }
        lastNanos = frameTimeNanos
        invalidate()
        Choreographer.getInstance().postFrameCallback(this)
    }

    override fun onDetachedFromWindow() {
        stopAnimating()
        super.onDetachedFromWindow()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        setMeasuredDimension(w, (78f * d).toInt())
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        rebuildShaders(w)
    }

    private fun rebuildShaders(w: Int) {
        if (w <= 0) return
        val wf = w.toFloat()
        val cr = Color.red(accentColor)
        val cg = Color.green(accentColor)
        val cb = Color.blue(accentColor)
        val cyanBlend = Color.argb(235, (cr * 0.55f + 40).toInt().coerceAtMost(255), (cg * 0.65f + 85).toInt().coerceAtMost(255), (cb * 0.75f + 95).toInt().coerceAtMost(255))

        mainWavePaint.shader = LinearGradient(
            0f, 0f, wf, 0f,
            intArrayOf(
                Color.argb(25, cr, cg, cb),
                Color.argb(235, cr, cg, cb),
                cyanBlend,
                Color.argb(235, cr, cg, cb),
                Color.argb(25, cr, cg, cb)
            ),
            floatArrayOf(0f, 0.22f, 0.50f, 0.78f, 1f),
            Shader.TileMode.CLAMP
        )
        glowPaint.shader = LinearGradient(
            0f, 0f, wf, 0f,
            intArrayOf(
                Color.TRANSPARENT,
                Color.argb(65, cr, cg, cb),
                Color.argb(95, cr, cg, cb),
                Color.argb(65, cr, cg, cb),
                Color.TRANSPARENT
            ),
            floatArrayOf(0f, 0.25f, 0.50f, 0.75f, 1f),
            Shader.TileMode.CLAMP
        )
        secondaryWavePaint.shader = LinearGradient(
            0f, 0f, wf, 0f,
            intArrayOf(
                Color.TRANSPARENT,
                Color.argb(150, 120, 225, 255),
                Color.argb(190, cr, cg, cb),
                Color.argb(150, 120, 225, 255),
                Color.TRANSPARENT
            ),
            floatArrayOf(0f, 0.22f, 0.50f, 0.78f, 1f),
            Shader.TileMode.CLAMP
        )
        ribbonFillPaint.shader = LinearGradient(
            0f, 0f, wf, 0f,
            intArrayOf(
                Color.TRANSPARENT,
                Color.argb(38, cr, cg, cb),
                Color.argb(58, cr, cg, cb),
                Color.argb(38, cr, cg, cb),
                Color.TRANSPARENT
            ),
            floatArrayOf(0f, 0.25f, 0.50f, 0.75f, 1f),
            Shader.TileMode.CLAMP
        )
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        val cy = h * 0.5f
        val maxAmp = h * 0.40f
        val samples = 64

        path1.reset()
        path2.reset()
        path3.reset()
        fillPath.reset()

        for (i in 0..samples) {
            val u = i.toFloat() / samples
            val x = u * w
            // Smooth bell envelope: tapers gracefully to zero at left/right screen edges
            val env = sin(u * PI).toFloat().let { it * it }
            val y1 = cy + sin(u * 10.5f + phase) * maxAmp * env * (0.76f + 0.24f * sin(phase * 0.7f))
            val y2 = cy - sin(u * 9.2f - phase * 1.15f + 0.8f) * maxAmp * 0.84f * env
            val y3 = cy + sin(u * 14.0f + phase * 1.45f + 2.1f) * maxAmp * 0.45f * env

            if (i == 0) {
                path1.moveTo(x, y1)
                path2.moveTo(x, y2)
                path3.moveTo(x, y3)
                fillPath.moveTo(x, y1)
            } else {
                path1.lineTo(x, y1)
                path2.lineTo(x, y2)
                path3.lineTo(x, y3)
                fillPath.lineTo(x, y1)
            }
        }

        // Close translucent ribbon fill between wave 1 and wave 2
        for (i in samples downTo 0) {
            val u = i.toFloat() / samples
            val x = u * w
            val env = sin(u * PI).toFloat().let { it * it }
            val y2 = cy - sin(u * 9.2f - phase * 1.15f + 0.8f) * maxAmp * 0.84f * env
            fillPath.lineTo(x, y2)
        }
        fillPath.close()

        canvas.drawPath(fillPath, ribbonFillPaint)
        canvas.drawPath(path1, glowPaint)
        canvas.drawPath(path1, mainWavePaint)
        canvas.drawPath(path2, secondaryWavePaint)
        canvas.drawPath(path3, secondaryWavePaint)
    }
}
