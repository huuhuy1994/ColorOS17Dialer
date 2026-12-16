package com.example.coloros17dialer.ui.glass

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.view.View
import com.example.coloros17dialer.core.storage.DialerPrefs

/**
 * 7-Day Liquid Glass Bar Chart displaying daily AI Shield blocked calls inside the Hero Stats Card.
 */
class ShieldWeeklyChartView(
    context: Context,
    private val palette: UnifiedGlassTokens.Palette
) : View(context) {

    private val d = resources.displayMetrics.density
    private var stats: List<DialerPrefs.DailyShieldStat> = emptyList()

    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = if (palette.isDark) Color.argb(65, 160, 195, 225) else Color.argb(55, 100, 120, 150)
    }
    private val barPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = palette.textMuted
        textSize = 10f * d
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    }
    private val countPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = palette.textSecondary
        textSize = 9.5f * d
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
    }
    private val rect = RectF()

    fun setStats(newStats: List<DialerPrefs.DailyShieldStat>) {
        stats = newStats
        invalidate()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        setMeasuredDimension(w, (76f * d).toInt())
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f || stats.isEmpty()) return

        val n = stats.size
        val colW = w / n
        val barW = (14f * d).coerceAtMost(colW * 0.42f)
        val topPad = 16f * d
        val botPad = 18f * d
        val maxBarH = (h - topPad - botPad).coerceAtLeast(10f * d)
        val maxVal = (stats.maxOfOrNull { it.blockedCount } ?: 0).coerceAtLeast(1)

        stats.forEachIndexed { idx, item ->
            val cx = colW * (idx + 0.5f)
            val left = cx - barW * 0.5f
            val right = cx + barW * 0.5f
            val baseBottom = h - botPad

            // Subtle frosted track
            rect.set(left, topPad, right, baseBottom)
            canvas.drawRoundRect(rect, barW * 0.5f, barW * 0.5f, trackPaint)

            // Active luminous bar
            val frac = (item.blockedCount.toFloat() / maxVal.toFloat()).coerceIn(0f, 1f)
            val barH = if (item.blockedCount == 0) 4f * d else (maxBarH * frac).coerceAtLeast(10f * d)
            val top = baseBottom - barH
            rect.set(left, top, right, baseBottom)

            val topCol = if (item.blockedCount > 0) palette.accentEmerald else Color.argb(90, 130, 160, 190)
            val botCol = if (item.blockedCount > 0) palette.accentCobalt else Color.argb(65, 90, 115, 140)
            barPaint.shader = LinearGradient(0f, top, 0f, baseBottom, topCol, botCol, Shader.TileMode.CLAMP)
            canvas.drawRoundRect(rect, barW * 0.5f, barW * 0.5f, barPaint)

            if (item.blockedCount > 0) {
                canvas.drawText(item.blockedCount.toString(), cx, top - 4f * d, countPaint)
            }
            val isToday = idx == n - 1
            labelPaint.color = if (isToday) palette.accentEmerald else palette.textMuted
            canvas.drawText(item.dayLabel, cx, h - 3f * d, labelPaint)
        }
    }
}
