package com.example.coloros17dialer.ui.glass

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.Drawable
import android.view.Choreographer
import android.view.View
import androidx.core.content.ContextCompat
import com.example.coloros17dialer.R
import kotlin.math.sin

/**
 * Iconic Glowing 3D Frosted Glass Shield Medallion (matching the approved ColorOS 17 v3.0 mockups).
 * Features 120Hz Choreographer-synced soft breathing aura rings, multi-layer translucent
 * squircle glass cushion, specular top rim, and trust-colored vector emblem inside.
 */
class ShieldMedallionView(
    context: Context,
    initialAccent: Int = Color.parseColor("#1ED396")
) : View(context), Choreographer.FrameCallback {

    private val d = resources.displayMetrics.density
    private var accentColor = initialAccent
    private var emblemDrawable: Drawable? = ContextCompat.getDrawable(context, R.drawable.ic_shield_check)?.mutate()

    private val auraPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val outerRingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.3f * d
    }
    private val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val innerCirclePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.5f * d
    }

    private val sqRect = RectF()
    private var pulsePhase = 0f
    private var lastNanos = 0L
    private var pulsing = false

    init {
        emblemDrawable?.setTint(Color.WHITE)
    }

    fun configure(accent: Int, iconRes: Int) {
        accentColor = accent
        emblemDrawable = ContextCompat.getDrawable(context, iconRes)?.mutate()?.apply {
            setTint(Color.WHITE)
        }
        rebuildShaders(width, height)
        invalidate()
    }

    fun startPulse() {
        if (pulsing) return
        pulsing = true
        lastNanos = 0L
        Choreographer.getInstance().postFrameCallback(this)
    }

    fun stopPulse() {
        if (!pulsing) return
        pulsing = false
        Choreographer.getInstance().removeFrameCallback(this)
    }

    override fun doFrame(frameTimeNanos: Long) {
        if (!pulsing) return
        if (lastNanos != 0L) {
            val dt = ((frameTimeNanos - lastNanos) / 1_000_000_000f).coerceIn(0f, 0.05f)
            pulsePhase += dt * 2.2f
        }
        lastNanos = frameTimeNanos
        invalidate()
        Choreographer.getInstance().postFrameCallback(this)
    }

    override fun onDetachedFromWindow() {
        stopPulse()
        super.onDetachedFromWindow()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val sz = (132f * d).toInt()
        setMeasuredDimension(sz, sz)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        rebuildShaders(w, h)
    }

    private fun rebuildShaders(w: Int, h: Int) {
        if (w <= 0 || h <= 0) return
        val cx = w * 0.5f
        val cy = h * 0.5f
        val r = minOf(w, h) * 0.5f
        val sqHalf = r * 0.68f
        sqRect.set(cx - sqHalf, cy - sqHalf, cx + sqHalf, cy + sqHalf)

        val cr = Color.red(accentColor)
        val cg = Color.green(accentColor)
        val cb = Color.blue(accentColor)

        auraPaint.shader = RadialGradient(
            cx, cy, r,
            intArrayOf(
                Color.argb(120, cr, cg, cb),
                Color.argb(46, cr, cg, cb),
                Color.TRANSPARENT
            ),
            floatArrayOf(0.32f, 0.68f, 1f),
            Shader.TileMode.CLAMP
        )

        bodyPaint.shader = LinearGradient(
            sqRect.left, sqRect.top, sqRect.right, sqRect.bottom,
            intArrayOf(
                Color.argb(185, (cr * 0.45f + 120).toInt().coerceAtMost(255), (cg * 0.45f + 125).toInt().coerceAtMost(255), (cb * 0.45f + 135).toInt().coerceAtMost(255)),
                Color.argb(155, (cr * 0.35f + 22).toInt(), (cg * 0.35f + 32).toInt(), (cb * 0.35f + 42).toInt())
            ),
            null,
            Shader.TileMode.CLAMP
        )

        innerCirclePaint.shader = RadialGradient(
            cx, cy - sqHalf * 0.2f, sqHalf * 0.85f,
            Color.argb(115, cr, cg, cb),
            Color.argb(26, cr, cg, cb),
            Shader.TileMode.CLAMP
        )

        rimPaint.shader = LinearGradient(
            sqRect.left, sqRect.top, sqRect.right, sqRect.bottom,
            intArrayOf(
                Color.argb(225, 235, 255, 250),
                Color.argb(110, cr, cg, cb),
                Color.argb(40, 255, 255, 255)
            ),
            floatArrayOf(0f, 0.55f, 1f),
            Shader.TileMode.CLAMP
        )
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        val cx = w * 0.5f
        val cy = h * 0.5f
        val r = minOf(w, h) * 0.5f
        val breath = (sin(pulsePhase) + 1f) * 0.5f // 0..1 smooth breathing

        // 1. Soft breathing radial glow
        auraPaint.alpha = (185 + (breath * 70f).toInt()).coerceIn(0, 255)
        canvas.drawCircle(cx, cy, r * (0.94f + breath * 0.06f), auraPaint)

        // 2. Subtle outer concentric glass echo ring
        val ringR = r * (0.76f + breath * 0.07f)
        outerRingPaint.color = Color.argb(
            (40 + (1f - breath) * 55f).toInt(),
            Color.red(accentColor), Color.green(accentColor), Color.blue(accentColor)
        )
        canvas.drawCircle(cx, cy, ringR, outerRingPaint)

        // 3. Multi-layer frosted glass squircle cushion
        val cornerR = sqRect.width() * 0.30f
        canvas.drawRoundRect(sqRect, cornerR, cornerR, bodyPaint)
        canvas.drawCircle(cx, cy, sqRect.width() * 0.38f, innerCirclePaint)
        canvas.drawRoundRect(sqRect, cornerR, cornerR, rimPaint)

        // 4. Crisp centered shield/status emblem
        val icHalf = (sqRect.width() * 0.25f).toInt()
        emblemDrawable?.setBounds(
            (cx - icHalf).toInt(),
            (cy - icHalf).toInt(),
            (cx + icHalf).toInt(),
            (cy + icHalf).toInt()
        )
        emblemDrawable?.draw(canvas)
    }
}
