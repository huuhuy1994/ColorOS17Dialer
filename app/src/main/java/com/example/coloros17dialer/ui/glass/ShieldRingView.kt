package com.example.coloros17dialer.ui.glass

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.view.View

/** Vòng tiến độ kiểu kính cho mức bảo vệ (số quyền đã cấp). */
class ShieldRingView(context: Context) : View(context) {
    var granted: Int = 0
        set(value) {
            field = value
            contentDescription = "$value trên $total quyền đã cấp"
            invalidate()
        }
    var total: Int = 4
    var accentColor: Int = Color.GREEN
    var trackColor: Int = Color.DKGRAY
    var textColor: Int = Color.WHITE

    private val density = context.resources.displayMetrics.density
    private val arcPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.DEFAULT_BOLD
    }
    private val rect = RectF()

    override fun onDraw(canvas: Canvas) {
        val stroke = density * 9f
        arcPaint.strokeWidth = stroke
        rect.set(stroke / 2f, stroke / 2f, width - stroke / 2f, height - stroke / 2f)
        arcPaint.color = trackColor
        canvas.drawArc(rect, 0f, 360f, false, arcPaint)
        arcPaint.color = accentColor
        val sweep = if (total <= 0) 0f else 360f * granted.coerceIn(0, total) / total
        canvas.drawArc(rect, -90f, sweep, false, arcPaint)
        textPaint.color = textColor
        textPaint.textSize = density * 20f
        canvas.drawText(
            "$granted/$total",
            width / 2f,
            height / 2f - (textPaint.descent() + textPaint.ascent()) / 2f,
            textPaint
        )
    }
}
