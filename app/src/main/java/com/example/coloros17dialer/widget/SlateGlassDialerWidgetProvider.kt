package com.example.coloros17dialer.widget

import android.Manifest
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.net.Uri
import android.os.Bundle
import android.provider.ContactsContract.CommonDataKinds.Phone
import android.view.View
import android.widget.RemoteViews
import com.example.coloros17dialer.R
import com.example.coloros17dialer.core.model.ShieldProfile
import com.example.coloros17dialer.core.storage.DialerPrefs
import com.example.coloros17dialer.ui.MainDialerActivity
import com.example.coloros17dialer.ui.glass.LiquidRibbons
import com.example.coloros17dialer.ui.glass.LiquidStyle
import kotlin.concurrent.thread

/**
 * Tiện ích màn hình chính: một tấm kính có bốn người hay gọi, ô "Tìm hoặc gọi", nút tập trung và nút bàn phím.
 * Kéo thấp còn một hàng thì chỉ giữ bốn người và nút bàn phím.
 */
class SlateGlassDialerWidgetProvider : AppWidgetProvider() {

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == ACTION_TOGGLE_FOCUS) {
            val prefs = DialerPrefs(context)
            prefs.shieldProfile = if (prefs.shieldProfile == ShieldProfile.FOCUS_NIGHT) ShieldProfile.STANDARD else ShieldProfile.FOCUS_NIGHT
            refreshAllWidgets(context)
        }
    }

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) = refreshAllWidgets(context)

    override fun onAppWidgetOptionsChanged(context: Context, appWidgetManager: AppWidgetManager, appWidgetId: Int, newOptions: Bundle) = refreshAllWidgets(context)

    /** Một ô trên hàng đầu: một người, hoặc lối tắt khi chưa đủ người. */
    private class Slot(val name: String, val icon: Int, val intent: Intent) {
        /** Tên dài thì chỉ giữ tên gọi, tức chữ cuối trong tên người Việt. */
        val short: String get() = name.trim().let { if (it.length <= 11) it else it.substringAfterLast(' ') }
    }

    companion object {
        const val ACTION_TOGGLE_FOCUS = "com.example.coloros17dialer.WIDGET_TOGGLE_FOCUS"

        fun refreshAllWidgets(context: Context) {
            val app = context.applicationContext
            val mgr = AppWidgetManager.getInstance(app) ?: return
            val ids = try { mgr.getAppWidgetIds(ComponentName(app, SlateGlassDialerWidgetProvider::class.java)) } catch (_: Throwable) { return }
            if (ids.isEmpty()) return
            thread(name = "widget") {
                for (id in ids) try {
                    val o = mgr.getAppWidgetOptions(id)
                    val w = o.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH).takeIf { it > 0 } ?: 340
                    val h = o.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT).takeIf { it > 0 } ?: 72
                    mgr.updateAppWidget(id, build(app, w, h))
                } catch (_: Throwable) {
                }
            }
        }

        /** Dựng tiện ích cho khung rộng [w], cao [h] dp. */
        internal fun build(context: Context, w: Int, h: Int): RemoteViews {
            val tall = h >= 116
            val v = RemoteViews(context.packageName, if (tall) R.layout.widget_dialer_slate else R.layout.widget_dialer_row)
            v.setImageViewBitmap(R.id.widget_glass, pane(context, w, h))

            val boxes = intArrayOf(R.id.widget_slot_1, R.id.widget_slot_2, R.id.widget_slot_3, R.id.widget_slot_4)
            val letters = intArrayOf(R.id.widget_letter_1, R.id.widget_letter_2, R.id.widget_letter_3, R.id.widget_letter_4)
            val icons = intArrayOf(R.id.widget_icon_1, R.id.widget_icon_2, R.id.widget_icon_3, R.id.widget_icon_4)
            val names = intArrayOf(R.id.widget_name_1, R.id.widget_name_2, R.id.widget_name_3, R.id.widget_name_4)
            slots(context).forEachIndexed { i, s ->
                if (s.icon == 0) v.setTextViewText(letters[i], s.name.trim().take(1).uppercase()) else v.setImageViewResource(icons[i], s.icon)
                v.setViewVisibility(letters[i], if (s.icon == 0) View.VISIBLE else View.GONE)
                v.setViewVisibility(icons[i], if (s.icon == 0) View.GONE else View.VISIBLE)
                if (tall) v.setTextViewText(names[i], s.short)
                v.setContentDescription(boxes[i], if (s.icon == 0) "Gọi ${s.name}" else s.name)
                v.setOnClickPendingIntent(boxes[i], activity(context, 5100 + i, s.intent))
            }
            // Khung hẹp: bớt một người và bỏ chữ trong ô tìm để không chồng lên nhau
            val narrow = w < 250
            v.setViewVisibility(boxes[3], if (narrow) View.GONE else View.VISIBLE)
            if (tall) v.setViewVisibility(R.id.widget_search_text, if (narrow) View.GONE else View.VISIBLE)
            v.setOnClickPendingIntent(R.id.widget_btn_keypad, activity(context, 5300, open(context, MainDialerActivity.ACTION_OPEN_KEYPAD)))
            if (tall) {
                v.setOnClickPendingIntent(R.id.widget_search, activity(context, 5301, open(context, MainDialerActivity.ACTION_OPEN_CONTACTS).putExtra(MainDialerActivity.EXTRA_SEARCH, true)))
                val focus = DialerPrefs(context).shieldProfile == ShieldProfile.FOCUS_NIGHT
                v.setInt(R.id.widget_btn_focus, "setBackgroundResource", if (focus) R.drawable.bg_widget_orb_on else R.drawable.bg_widget_orb)
                v.setContentDescription(R.id.widget_btn_focus, if (focus) "Đang tập trung, chạm để tắt" else "Bật chế độ tập trung")
                v.setOnClickPendingIntent(
                    R.id.widget_btn_focus,
                    PendingIntent.getBroadcast(
                        context, 5001, Intent(context, SlateGlassDialerWidgetProvider::class.java).apply { action = ACTION_TOGGLE_FOCUS },
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                    )
                )
            }
            return v
        }

        private fun open(context: Context, act: String) = Intent(context, MainDialerActivity::class.java).apply {
            action = act
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }

        private fun activity(context: Context, code: Int, intent: Intent): PendingIntent =
            PendingIntent.getActivity(context, code, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

        /** Gọi nhanh trước, rồi danh bạ yêu thích, còn thiếu thì thêm lối tắt. */
        private fun slots(context: Context): List<Slot> {
            fun call(name: String, number: String) = Slot(name, 0, open(context, Intent.ACTION_DIAL).setData(Uri.fromParts("tel", number, null)))
            val people = LinkedHashMap<String, Slot>()
            DialerPrefs(context).getAllSpeedDials().values.forEach { people.getOrPut(it.normalizedNumber.takeLast(9)) { call(it.name, it.normalizedNumber) } }
            if (people.size < 4 && context.checkSelfPermission(Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED) try {
                context.contentResolver.query(Phone.CONTENT_URI, arrayOf(Phone.DISPLAY_NAME, Phone.NUMBER, Phone.CONTACT_ID), "${Phone.STARRED} = 1", null, Phone.DISPLAY_NAME)?.use { c ->
                    val seen = HashSet<Long>()
                    while (c.moveToNext() && people.size < 4) {
                        val name = c.getString(0) ?: continue
                        val number = c.getString(1)?.filter { it.isDigit() || it == '+' }.orEmpty()
                        if (number.isNotEmpty() && seen.add(c.getLong(2))) people.getOrPut(number.takeLast(9)) { call(name, number) }
                    }
                }
            } catch (_: Throwable) {
            }
            val spare = listOf(
                Slot("Cuộc nhỡ", R.drawable.ic_redial_loop, open(context, MainDialerActivity.ACTION_OPEN_MISSED)),
                Slot("Danh bạ", R.drawable.ic_nav_contacts, open(context, MainDialerActivity.ACTION_OPEN_CONTACTS)),
                Slot("Khiên", R.drawable.ic_nav_shield, open(context, MainDialerActivity.ACTION_OPEN_SHIELD)),
                Slot("Gần đây", R.drawable.ic_nav_recents, open(context, Intent.ACTION_MAIN))
            )
            return (people.values.take(4) + spare).take(4)
        }

        /** Tấm kính vẽ sẵn: dải sáng nhìn qua kính, lớp phủ tối, mép bắt sáng và vệt màu hắt ở đáy. */
        private fun pane(context: Context, wDp: Int, hDp: Int): Bitmap {
            val d = context.resources.displayMetrics.density.coerceAtMost(2.6f)
            val w = (wDp * d).toInt().coerceIn(40, 1400); val h = (hDp * d).toInt().coerceIn(40, 1400)
            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val c = Canvas(bmp)
            val p = Paint(Paint.ANTI_ALIAS_FLAG)
            val box = RectF(d, d, w - d, h - d)
            val r = minOf(28f * d, box.height() / 2f)
            p.color = 0xE0122A30.toInt(); c.drawRoundRect(box, r, r, p)
            c.save()
            c.clipPath(Path().apply { addRoundRect(box, r, r, Path.Direction.CW) })
            // Phóng dải sáng cho vừa tấm kính nhỏ
            c.save(); c.translate(0f, -h * 0.55f); LiquidRibbons(true, 0xFF12A37C.toInt(), 0xFF2A6FB8.toInt(), 0xFF6B3F86.toInt(), 0.85f).draw(c, w.toFloat(), h * 2.6f); c.restore()
            p.shader = LinearGradient(0f, 0f, 0f, h.toFloat(), intArrayOf(0x52FFFFFF, 0x14FFFFFF, 0x40101C22), floatArrayOf(0f, 0.28f, 1f), Shader.TileMode.CLAMP); c.drawRect(box, p)
            p.shader = RadialGradient(w * 0.5f, h * 1.12f, w * 0.62f, LiquidStyle.alpha(0xFF3CDCAA.toInt(), 0.42f), Color.TRANSPARENT, Shader.TileMode.CLAMP); c.drawRect(box, p)
            c.restore()
            p.style = Paint.Style.STROKE; p.strokeWidth = 1.1f * d
            p.shader = LinearGradient(0f, 0f, w.toFloat(), h.toFloat(), intArrayOf(0xE6FFFFFF.toInt(), 0x47FFFFFF, 0xA6FFFFFF.toInt()), floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP)
            box.inset(0.55f * d, 0.55f * d); c.drawRoundRect(box, r, r, p)
            return bmp
        }
    }
}
