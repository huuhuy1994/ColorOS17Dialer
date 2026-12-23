package com.example.coloros17dialer.ui.glass

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.util.TypedValue
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import kotlin.math.abs
import kotlin.math.min

/**
 * Thanh chữ cái cuộn nhanh ở cạnh phải danh bạ.
 * Chữ gần ngón tay phóng to theo hình sóng và có bong bóng hiện chữ đang chọn.
 * View rộng hơn cột chữ để vẽ hiệu ứng, nhưng chỉ nhận chạm ở cột sát mép phải.
 */
class AlphabetIndexView(context: Context) : View(context) {
    var labels: List<String> = emptyList()
        set(value) {
            field = value
            activeIndex = -1
            visibility = if (value.size >= 3) VISIBLE else GONE
            invalidate()
        }
    var normalColor: Int = Color.WHITE
    var activeColor: Int = Color.GREEN
    var reduceMotion: Boolean = false
    var onLabelSelected: ((String) -> Unit)? = null

    private val density = context.resources.displayMetrics.density
    private val columnWidth = 24f * density

    private var activeIndex = -1
    private var touching = false
    private var fingerY = 0f
    private var shownY = 0f
    private var activation = 0f

    private val letterPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.DEFAULT_BOLD
    }
    private val bubblePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bubbleTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.DEFAULT_BOLD
    }

    init {
        contentDescription = "Cuộn nhanh theo chữ cái"
    }

    private fun cellHeight(): Float =
        if (labels.isEmpty()) 0f else min(height.toFloat() / labels.size, density * 20f)

    private fun topOffset(): Float = (height - cellHeight() * labels.size) / 2f

    private fun display(label: String): String = if (label.length > 1) "★" else label

    override fun onDraw(canvas: Canvas) {
        if (labels.isEmpty()) return
        val target = if (touching) 1f else 0f
        activation = if (reduceMotion) target else activation + (target - activation) * 0.22f
        shownY = if (reduceMotion) fingerY else shownY + (fingerY - shownY) * 0.4f

        val cell = cellHeight()
        val top = topOffset()
        val maxText = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 11.5f, resources.displayMetrics)
        val baseSize = min(cell * 0.72f, maxText)
        val columnX = width - columnWidth / 2f
        val reach = cell * 4f

        for ((i, label) in labels.withIndex()) {
            val centerY = top + cell * i + cell / 2f
            val near = (1f - abs(centerY - shownY) / reach).coerceAtLeast(0f)
            val wave = near * near * activation
            letterPaint.textSize = baseSize * (1f + 0.9f * wave)
            letterPaint.color = if (i == activeIndex && touching) activeColor else normalColor
            val x = columnX - wave * density * 24f
            val y = centerY - (letterPaint.descent() + letterPaint.ascent()) / 2f
            canvas.drawText(display(label), x, y, letterPaint)
        }

        if (activation > 0.02f && activeIndex in labels.indices) {
            val radius = density * 26f * activation
            val bubbleX = width - columnWidth - density * 44f
            val maxY = (height - radius).coerceAtLeast(radius)
            val bubbleY = shownY.coerceIn(radius, maxY)
            bubblePaint.color = activeColor
            bubblePaint.alpha = (240 * activation).toInt().coerceIn(0, 255)
            canvas.drawCircle(bubbleX, bubbleY, radius, bubblePaint)
            bubbleTextPaint.color = Color.WHITE
            bubbleTextPaint.alpha = (255 * activation).toInt().coerceIn(0, 255)
            bubbleTextPaint.textSize = density * 22f * activation
            canvas.drawText(
                display(labels[activeIndex]),
                bubbleX,
                bubbleY - (bubbleTextPaint.descent() + bubbleTextPaint.ascent()) / 2f,
                bubbleTextPaint
            )
        }

        if (abs(target - activation) > 0.01f || abs(fingerY - shownY) > 0.5f) {
            postInvalidateOnAnimation()
        } else {
            activation = target
        }
    }

    private fun select(y: Float) {
        fingerY = y.coerceIn(0f, height.toFloat())
        val cell = cellHeight()
        if (cell <= 0f) return
        val index = ((fingerY - topOffset()) / cell).toInt().coerceIn(0, labels.size - 1)
        if (index != activeIndex) {
            activeIndex = index
            performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
            onLabelSelected?.invoke(labels[index])
        }
        invalidate()
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (labels.isEmpty()) return false
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                // Chạm ngoài cột chữ thì để danh sách bên dưới xử lý.
                if (event.x < width - columnWidth - density * 6f) return false
                parent?.requestDisallowInterceptTouchEvent(true)
                touching = true
                activeIndex = -1
                shownY = event.y
                select(event.y)
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (!touching) return false
                select(event.y)
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                touching = false
                invalidate()
                return true
            }
        }
        return super.onTouchEvent(event)
    }
}
