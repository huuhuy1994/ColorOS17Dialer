package com.example.coloros17dialer.ui.glass

import android.animation.ValueAnimator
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
import android.view.MotionEvent
import android.view.View
import android.view.animation.DecelerateInterpolator
import androidx.core.content.ContextCompat
import com.example.coloros17dialer.R
import kotlin.math.abs

/**
 * Bilaterally symmetrical ColorOS 17 + iOS 27 Liquid Glass Incoming Call Capsule:
 * - Left: Coral-Crimson frosted glass Decline orb ("Từ chối")
 * - Center: Subtle directional chevrons ("‹  Trượt  ›")
 * - Right: Emerald-Jade frosted glass Answer orb ("Trả lời")
 * Supports BOTH smooth drag-to-slide AND instant single-tap on either orb.
 */
class IncomingCallSliderView(
    context: Context,
    private val palette: UnifiedGlassTokens.Palette,
    private val onAnswer: () -> Unit,
    private val onDecline: () -> Unit
) : View(context) {

    var isLockedInPocket: Boolean = false

    private val d = resources.displayMetrics.density
    private val capsuleBg = UnifiedGlassTokens.glassCard(palette, d, radiusDp = 38f, isCapsuleDock = true)
    private val iconDecline: Drawable? = ContextCompat.getDrawable(context, R.drawable.ic_phone_end)?.mutate()
    private val iconAnswer: Drawable? = ContextCompat.getDrawable(context, R.drawable.ic_phone_filled)?.mutate()

    private val orbPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val orbGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val orbRimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.2f * d
        color = Color.argb(150, 255, 255, 255)
    }
    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = palette.textPrimary
        textSize = 11.5f * d
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    }
    private val hintPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = palette.textSecondary
        textSize = 13f * d
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create("sans-serif", Typeface.NORMAL)
    }

    private var activeDragSide = 0 // -1 = left(decline), +1 = right(answer), 0 = none
    private var dragOffsetPx = 0f
    private var downX = 0f
    private var downY = 0f
    private var resetAnim: ValueAnimator? = null

    init {
        iconDecline?.setTint(Color.WHITE)
        iconAnswer?.setTint(Color.WHITE)
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        setMeasuredDimension(w, (92f * d).toInt())
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        val capH = 74f * d
        val capTop = (h - capH) * 0.5f

        capsuleBg.setBounds(0, capTop.toInt(), w.toInt(), (capTop + capH).toInt())
        capsuleBg.draw(canvas)

        val orbR = 30f * d
        val pad = 7f * d
        val leftBaseCx = pad + orbR
        val rightBaseCx = w - pad - orbR
        val cy = capTop + capH * 0.5f

        val leftCx = if (activeDragSide == -1) (leftBaseCx + dragOffsetPx).coerceIn(leftBaseCx, w * 0.5f) else leftBaseCx
        val rightCx = if (activeDragSide == 1) (rightBaseCx + dragOffsetPx).coerceIn(w * 0.5f, rightBaseCx) else rightBaseCx

        // Center subtle slide cue
        val hintAlpha = (210 * (1f - (abs(dragOffsetPx) / (w * 0.25f)).coerceIn(0f, 1f))).toInt()
        hintPaint.alpha = hintAlpha
        canvas.drawText("‹   Trượt   ›", w * 0.5f, cy + 4.5f * d, hintPaint)

        // Left Coral Decline Orb
        drawGlassOrb(
            canvas = canvas,
            cx = leftCx,
            cy = cy,
            r = orbR,
            topCol = palette.accentCoral,
            botCol = palette.accentCoralDeep,
            glowCol = palette.accentCoral,
            icon = iconDecline,
            label = "Từ chối"
        )

        // Right Emerald Answer Orb
        drawGlassOrb(
            canvas = canvas,
            cx = rightCx,
            cy = cy,
            r = orbR,
            topCol = palette.accentEmerald,
            botCol = palette.accentEmeraldDeep,
            glowCol = palette.accentEmerald,
            icon = iconAnswer,
            label = "Trả lời"
        )
    }

    private fun drawGlassOrb(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        r: Float,
        topCol: Int,
        botCol: Int,
        glowCol: Int,
        icon: Drawable?,
        label: String
    ) {
        orbGlowPaint.shader = RadialGradient(
            cx, cy, r * 1.45f,
            Color.argb(95, Color.red(glowCol), Color.green(glowCol), Color.blue(glowCol)),
            Color.TRANSPARENT,
            Shader.TileMode.CLAMP
        )
        canvas.drawCircle(cx, cy, r * 1.45f, orbGlowPaint)

        orbPaint.shader = LinearGradient(cx, cy - r, cx, cy + r, topCol, botCol, Shader.TileMode.CLAMP)
        canvas.drawCircle(cx, cy, r, orbPaint)
        canvas.drawCircle(cx, cy, r - 0.6f * d, orbRimPaint)

        val icSize = (20f * d).toInt()
        val icTop = (cy - 15f * d).toInt()
        icon?.setBounds((cx - icSize / 2f).toInt(), icTop, (cx + icSize / 2f).toInt(), icTop + icSize)
        icon?.draw(canvas)

        canvas.drawText(label, cx, cy + 16.5f * d, labelPaint)
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (isLockedInPocket) return true
        val w = width.toFloat().coerceAtLeast(1f)
        val triggerDist = w * 0.24f

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                resetAnim?.cancel()
                downX = event.x
                downY = event.y
                dragOffsetPx = 0f
                activeDragSide = when {
                    downX < w * 0.42f -> -1
                    downX > w * 0.58f -> 1
                    else -> 0
                }
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                val dx = event.x - downX
                if (activeDragSide == -1) {
                    dragOffsetPx = dx.coerceAtLeast(0f)
                    invalidate()
                } else if (activeDragSide == 1) {
                    dragOffsetPx = dx.coerceAtMost(0f)
                    invalidate()
                }
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                val dx = event.x - downX
                val dy = event.y - downY
                val isTap = abs(dx) < 16f * d && abs(dy) < 16f * d

                if (activeDragSide == -1 && (isTap || dx > triggerDist)) {
                    onDecline()
                    snapBack()
                } else if (activeDragSide == 1 && (isTap || -dx > triggerDist)) {
                    onAnswer()
                    snapBack()
                } else {
                    snapBack()
                }
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    private fun snapBack() {
        val start = dragOffsetPx
        resetAnim?.cancel()
        resetAnim = ValueAnimator.ofFloat(start, 0f).apply {
            duration = 180L
            interpolator = DecelerateInterpolator()
            addUpdateListener {
                dragOffsetPx = it.animatedValue as Float
                invalidate()
            }
            start()
        }
        activeDragSide = 0
    }
}
