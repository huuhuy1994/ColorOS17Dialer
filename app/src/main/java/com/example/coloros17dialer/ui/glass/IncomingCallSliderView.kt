package com.example.coloros17dialer.ui.glass

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.view.Choreographer
import android.view.MotionEvent
import android.view.View
import androidx.core.content.ContextCompat
import androidx.dynamicanimation.animation.FloatValueHolder
import androidx.dynamicanimation.animation.SpringAnimation
import androidx.dynamicanimation.animation.SpringForce
import com.example.coloros17dialer.R
import kotlin.math.abs
import kotlin.math.sin

/**
 * Exact ColorOS 17 v3.0 Incoming Call Gesture Bar (matching the approved mockup):
 * - Left (76% width): Wide translucent Liquid Glass track reading "Trượt để nghe  ›››"
 *   with a glowing emerald-jade circular glass puck on the left that glides smoothly right
 *   using 120Hz Spring Physics.
 * - Right (24% width): Standalone luminous coral-crimson circular Decline orb (tap to reject).
 */
class IncomingCallSliderView(
    context: Context,
    private val palette: UnifiedGlassTokens.Palette,
    private val onAnswer: () -> Unit,
    private val onDecline: () -> Unit
) : View(context), Choreographer.FrameCallback {

    var isLockedInPocket: Boolean = false

    private val d = resources.displayMetrics.density
    private val trackBg = UnifiedGlassTokens.glassCard(
        palette = palette,
        density = d,
        radiusDp = 34f,
        tintColor = palette.accentEmerald,
        tintStrength = 0.14f,
        isCapsuleDock = true
    )
    private val iconAnswer: Drawable? = ContextCompat.getDrawable(context, R.drawable.ic_phone_filled)?.mutate()
    private val iconDecline: Drawable? = ContextCompat.getDrawable(context, R.drawable.ic_phone_end)?.mutate()

    private val orbPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.25f * d
        color = Color.argb(165, 255, 255, 255)
    }
    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = palette.textPrimary
        textSize = 14.5f * d
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    }
    private val chevronPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = palette.accentEmerald
        textSize = 15.5f * d
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
    }

    private var dragOffsetPx = 0f
    private var maxDragPx = 1f
    private var downX = 0f
    private var downY = 0f
    private var touchMode = 0 // 1 = dragging answer track, 2 = pressing decline orb
    private var declineScale = 1f
    private var shimmerPhase = 0f
    private var lastNanos = 0L
    private var shimmerRunning = false
    private var springBackAnim: SpringAnimation? = null

    init {
        iconAnswer?.setTint(Color.WHITE)
        iconDecline?.setTint(Color.WHITE)
    }

    fun startShimmer() {
        if (shimmerRunning) return
        shimmerRunning = true
        lastNanos = 0L
        Choreographer.getInstance().postFrameCallback(this)
    }

    fun stopShimmer() {
        if (!shimmerRunning) return
        shimmerRunning = false
        Choreographer.getInstance().removeFrameCallback(this)
    }

    override fun doFrame(frameTimeNanos: Long) {
        if (!shimmerRunning) return
        if (lastNanos != 0L) {
            val dt = ((frameTimeNanos - lastNanos) / 1_000_000_000f).coerceIn(0f, 0.05f)
            shimmerPhase += dt * 4.5f
        }
        lastNanos = frameTimeNanos
        invalidate()
        Choreographer.getInstance().postFrameCallback(this)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        startShimmer()
    }

    override fun onDetachedFromWindow() {
        stopShimmer()
        springBackAnim?.cancel()
        super.onDetachedFromWindow()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        setMeasuredDimension(w, (78f * d).toInt())
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        val barH = 66f * d
        val barTop = (h - barH) * 0.5f
        val cy = h * 0.5f
        val gap = 12f * d
        val declineR = barH * 0.5f
        val trackRight = (w - barH - gap).coerceAtLeast(barH * 2f)
        val puckR = (barH - 10f * d) * 0.5f
        val puckMinCx = 5f * d + puckR
        val puckMaxCx = trackRight - 5f * d - puckR
        maxDragPx = (puckMaxCx - puckMinCx).coerceAtLeast(1f)

        // 1. Wide Liquid Glass Track ("Trượt để nghe")
        trackBg.setBounds(0, barTop.toInt(), trackRight.toInt(), (barTop + barH).toInt())
        trackBg.draw(canvas)

        val progress = (dragOffsetPx / maxDragPx).coerceIn(0f, 1f)
        val textAlpha = ((1f - progress * 1.4f).coerceIn(0f, 1f) * 235f).toInt()

        // Centered label + 3 shimmering directional chevrons
        val labelCx = (puckMinCx + puckR + trackRight - 14f * d) * 0.5f - 8f * d
        labelPaint.alpha = textAlpha
        canvas.drawText("Trượt để nghe", labelCx, cy + 5f * d, labelPaint)

        val chevBaseX = trackRight - 32f * d
        for (k in 0..2) {
            val pulse = ((sin(shimmerPhase - k * 0.85f) + 1f) * 0.5f)
            chevronPaint.alpha = ((0.25f + 0.75f * pulse) * textAlpha).toInt().coerceIn(0, 255)
            canvas.drawText("›", chevBaseX + k * 7.5f * d, cy + 5.5f * d, chevronPaint)
        }

        // 2. Luminous Emerald Sliding Answer Puck
        val puckCx = (puckMinCx + dragOffsetPx).coerceIn(puckMinCx, puckMaxCx)
        drawLuminousOrb(
            canvas = canvas,
            cx = puckCx,
            cy = cy,
            r = puckR,
            topCol = palette.accentEmerald,
            botCol = palette.accentEmeraldDeep,
            glowCol = palette.accentEmerald,
            icon = iconAnswer
        )

        // 3. Standalone Luminous Coral Decline Orb on the Right
        val declineCx = w - declineR
        drawLuminousOrb(
            canvas = canvas,
            cx = declineCx,
            cy = cy,
            r = declineR * declineScale,
            topCol = palette.accentCoral,
            botCol = palette.accentCoralDeep,
            glowCol = palette.accentCoral,
            icon = iconDecline
        )
    }

    private fun drawLuminousOrb(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        r: Float,
        topCol: Int,
        botCol: Int,
        glowCol: Int,
        icon: Drawable?
    ) {
        glowPaint.shader = RadialGradient(
            cx, cy, r * 1.38f,
            Color.argb(95, Color.red(glowCol), Color.green(glowCol), Color.blue(glowCol)),
            Color.TRANSPARENT,
            Shader.TileMode.CLAMP
        )
        canvas.drawCircle(cx, cy, r * 1.38f, glowPaint)

        orbPaint.shader = LinearGradient(cx, cy - r, cx, cy + r, topCol, botCol, Shader.TileMode.CLAMP)
        canvas.drawCircle(cx, cy, r, orbPaint)
        canvas.drawCircle(cx, cy, r - 0.6f * d, rimPaint)

        val icSize = (23f * d).toInt()
        icon?.setBounds(
            (cx - icSize / 2f).toInt(),
            (cy - icSize / 2f).toInt(),
            (cx + icSize / 2f).toInt(),
            (cy + icSize / 2f).toInt()
        )
        icon?.draw(canvas)
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (isLockedInPocket) return true
        val w = width.toFloat().coerceAtLeast(1f)
        val declineStart = w - 74f * d

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                springBackAnim?.cancel()
                downX = event.x
                downY = event.y
                if (downX >= declineStart) {
                    touchMode = 2
                    declineScale = 0.92f
                    invalidate()
                } else {
                    touchMode = 1
                    dragOffsetPx = 0f
                }
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (touchMode == 1) {
                    dragOffsetPx = (event.x - downX).coerceIn(0f, maxDragPx)
                    invalidate()
                }
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                val dx = event.x - downX
                val dy = event.y - downY
                val isTap = abs(dx) < 16f * d && abs(dy) < 16f * d

                if (touchMode == 2) {
                    declineScale = 1f
                    invalidate()
                    if (event.actionMasked == MotionEvent.ACTION_UP && event.x >= declineStart - 16f * d) {
                        onDecline()
                    }
                } else if (touchMode == 1) {
                    if (dragOffsetPx >= maxDragPx * 0.66f || (isTap && downX < 74f * d)) {
                        onAnswer()
                    }
                    springSnapBack()
                }
                touchMode = 0
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    private fun springSnapBack() {
        val holder = FloatValueHolder(dragOffsetPx)
        springBackAnim?.cancel()
        springBackAnim = SpringAnimation(holder).apply {
            spring = SpringForce(0f).apply {
                stiffness = 280f
                dampingRatio = 0.78f
            }
            addUpdateListener { _, value, _ ->
                dragOffsetPx = value.coerceAtLeast(0f)
                invalidate()
            }
            start()
        }
    }
}
