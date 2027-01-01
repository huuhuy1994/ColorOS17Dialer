package com.example.coloros17dialer.ui.glass

import android.content.Context
import com.example.coloros17dialer.R
import com.example.coloros17dialer.core.reminder.CallBackReminderScheduler
import java.util.Calendar

/** Các mốc nhắc gọi lại. Mốc theo giờ cố định luôn là lần kế tiếp đồng hồ tới giờ đó. */
object ReminderTimes {
    class Option(val big: String, val small: String, val minutes: Int, val spoken: String)

    fun options(nowMs: Long): List<Option> {
        val evening = minutesUntil(nowMs, 20)
        val morning = minutesUntil(nowMs, 8)
        val hour = Calendar.getInstance().apply { timeInMillis = nowMs }.get(Calendar.HOUR_OF_DAY)
        return listOf(
            Option("15", "phút", 15, "sau 15 phút"),
            Option("30", "phút", 30, "sau 30 phút"),
            Option("1", "giờ", 60, "sau 1 giờ"),
            Option("2", "giờ", 120, "sau 2 giờ"),
            Option("Tối", if (hour >= 20) "mai 20:00" else "20:00", evening, if (hour >= 20) "lúc 20:00 ngày mai" else "lúc 20:00 tối nay"),
            Option(if (hour < 8) "Sáng" else "Mai", "08:00", morning, if (hour < 8) "lúc 8:00 sáng nay" else "lúc 8:00 sáng mai")
        )
    }

    /** Số phút, làm tròn lên, tới lần kế tiếp đồng hồ chỉ [hour] giờ đúng. */
    fun minutesUntil(nowMs: Long, hour: Int): Int {
        val at = Calendar.getInstance().apply {
            timeInMillis = nowMs
            set(Calendar.HOUR_OF_DAY, hour); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
            if (timeInMillis <= nowMs) add(Calendar.DAY_OF_YEAR, 1)
        }
        return ((at.timeInMillis - nowMs + 59_999L) / 60_000L).toInt().coerceIn(1, 1440)
    }
}

object ReminderSheet {
    /** [done] nhận kết quả và cách đọc mốc đã chọn, ví dụ "sau 30 phút". */
    fun show(context: Context, palette: UnifiedGlassTokens.Palette, name: String, number: String, done: (Boolean, String) -> Unit) {
        val options = ReminderTimes.options(System.currentTimeMillis())
        var picked = 1
        val d = context.resources.displayMetrics.density
        val bar = GlassActionBar(context, palette, 60f)
        fun label() = "Nhắc " + options[picked].spoken
        lateinit var grid: GlassGrid
        grid = GlassGrid(context, palette, 3, (92 * d).toInt(), options.map { GlassGrid.Item(big = it.big, label = it.small) }, 28f) { i ->
            picked = i
            grid.choose(i)
            bar.mainLabel.text = label()
            bar.main.contentDescription = label()
        }
        grid.choose(picked)
        LiquidGlassBottomSheet.showPanel(context, palette, "Nhắc gọi lại", name, grid, bar) { dialog ->
            bar.side(R.drawable.ic_g_close, "Đóng") { dialog.dismiss() }
            bar.green(R.drawable.ic_alarm_callback, label()) {
                dialog.dismiss()
                val o = options[picked]
                done(CallBackReminderScheduler.scheduleReminder(context, number, name, o.minutes), o.spoken)
            }
        }
    }
}
