package com.example.coloros17dialer.ui.glass

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View

/**
 * 120Hz Translucent Liquid Glass A-Z Fast Scroller Rail for Contacts.
 * Touching or gliding vertically along the rail jumps immediately to the matching letter,
 * ticks subtle haptics on each letter change, and shows a luminous magnified letter bubble.
 */
class AlphabetFastScrollerView(
    context: Context,
    private val palette: UnifiedGlassTokens.Palette,
    private val onLetterSelected: (Char) -> Unit
) : View(context) {

    private val letters = listOf(
        '★', 'A', 'B', 'C', 'D', 'Đ', 'E', 'G', 'H', 'I', 'K', 'L',
        'M', 'N', 'O', 'P', 'Q', 'R', 'S', 'T', 'U', 'V', 'X', 'Y', '#'
    )
    private val d = resources.displayMetrics.density
    private var activeIndex = -1
    private var isDragging = false

    private val railBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = if (palette.isDark) Color.argb(128, 28, 40, 56) else Color.argb(175, 245, 250, 255)
    }
    private val railRimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1f * d
        color = palette.topRimBright
    }
    private val letterPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        textSize = 9.5f * d
        typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
    }
    private val bubbleBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = palette.accentEmerald
    }
    private val bubbleTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textAlign = Paint.Align.CENTER
        textSize = 22f * d
        typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
    }
    private val railRect = RectF()

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val h = MeasureSpec.getSize(heightMeasureSpec)
        // Reserve 78dp width so the floating magnified bubble can render smoothly to the left of the 22dp rail
        setMeasuredDimension((78f * d).toInt(), h)
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val railW = 20f * d
        val railLeft = w - railW - 2f * d
        val railRight = w - 2f * d
        val padV = 6f * d
        railRect.set(railLeft, padV, railRight, h - padV)

        canvas.drawRoundRect(railRect, railW * 0.5f, railW * 0.5f, railBgPaint)
        canvas.drawRoundRect(railRect, railW * 0.5f, railW * 0.5f, railRimPaint)

        val innerH = (railRect.height() - 10f * d).coerceAtLeast(1f)
        val step = innerH / letters.size
        val railCx = (railLeft + railRight) * 0.5f

        letters.forEachIndexed { idx, ch ->
            val cy = railRect.top + 5f * d + step * (idx + 0.5f)
            val isAct = isDragging && idx == activeIndex
            letterPaint.color = if (isAct) palette.accentEmerald else palette.textSecondary
            canvas.drawText(ch.toString(), railCx, cy + 3.2f * d, letterPaint)

            if (isAct) {
                val bubbleR = 22f * d
                val bx = railLeft - bubbleR - 10f * d
                val by = cy.coerceIn(bubbleR + 4f * d, h - bubbleR - 4f * d)
                canvas.drawCircle(bx, by, bubbleR, bubbleBgPaint)
                canvas.drawText(ch.toString(), bx, by + 7.5f * d, bubbleTextPaint)
            }
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        val railHitStart = width - 34f * d
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                if (event.x < railHitStart) return false
                parent?.requestDisallowInterceptTouchEvent(true)
                isDragging = true
                updateIndexFromY(event.y)
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (!isDragging) return false
                updateIndexFromY(event.y)
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (isDragging) {
                    isDragging = false
                    activeIndex = -1
                    invalidate()
                    return true
                }
            }
        }
        return super.onTouchEvent(event)
    }

    private fun updateIndexFromY(y: Float) {
        val top = railRect.top + 5f * d
        val innerH = (railRect.height() - 10f * d).coerceAtLeast(1f)
        val idx = (((y - top) / innerH) * letters.size).toInt().coerceIn(0, letters.lastIndex)
        if (idx != activeIndex) {
            activeIndex = idx
            performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
            onLetterSelected(letters[idx])
            invalidate()
        }
    }
}
