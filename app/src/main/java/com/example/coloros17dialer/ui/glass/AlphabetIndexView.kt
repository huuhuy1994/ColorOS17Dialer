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

/** Thanh chữ cái cuộn nhanh ở cạnh phải danh bạ. */
class AlphabetIndexView(context: Context) : View(context) {
    var labels: List<String> = emptyList()
        set(value) {
            field = value
            visibility = if (value.size >= 3) VISIBLE else GONE
            invalidate()
        }
    var normalColor: Int = Color.WHITE
    var activeColor: Int = Color.GREEN
    var onLabelSelected: ((String) -> Unit)? = null

    private var activeIndex = -1
    private val density = context.resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.DEFAULT_BOLD
    }

    init {
        contentDescription = "Cuộn nhanh theo chữ cái"
    }

    private fun cellHeight(): Float =
        if (labels.isEmpty()) 0f else minOf(height.toFloat() / labels.size, density * 20f)

    override fun onDraw(canvas: Canvas) {
        if (labels.isEmpty()) return
        val cell = cellHeight()
        val top = (height - cell * labels.size) / 2f
        val maxText = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 11.5f, resources.displayMetrics)
        paint.textSize = minOf(cell * 0.72f, maxText)
        for ((i, label) in labels.withIndex()) {
            paint.color = if (i == activeIndex) activeColor else normalColor
            val text = if (label.length > 1) "★" else label
            val y = top + cell * i + cell / 2f - (paint.descent() + paint.ascent()) / 2f
            canvas.drawText(text, width / 2f, y, paint)
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (labels.isEmpty()) return false
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                val cell = cellHeight()
                val top = (height - cell * labels.size) / 2f
                val index = ((event.y - top) / cell).toInt().coerceIn(0, labels.size - 1)
                if (index != activeIndex) {
                    activeIndex = index
                    invalidate()
                    performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                    onLabelSelected?.invoke(labels[index])
                }
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                activeIndex = -1
                invalidate()
                return true
            }
        }
        return super.onTouchEvent(event)
    }
}
