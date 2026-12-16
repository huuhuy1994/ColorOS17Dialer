package com.example.coloros17dialer.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.RemoteViews
import com.example.coloros17dialer.R
import com.example.coloros17dialer.core.model.ShieldProfile
import com.example.coloros17dialer.core.storage.DialerPrefs
import com.example.coloros17dialer.ui.MainDialerActivity

/**
 * Smoked Slate Glass 4x1 / 2x2 Home Screen Widget.
 * Displays real-time AI Shield blocked counter, 1-tap Focus Mode toggle,
 * and 4 quick-action / VIP speed-dial slots matching the ColorOS 17 Slate Glass ecosystem.
 */
class SlateGlassDialerWidgetProvider : AppWidgetProvider() {

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == ACTION_TOGGLE_FOCUS) {
            val prefs = DialerPrefs(context)
            prefs.shieldProfile = if (prefs.shieldProfile == ShieldProfile.FOCUS_NIGHT) {
                ShieldProfile.STANDARD
            } else {
                ShieldProfile.FOCUS_NIGHT
            }
            refreshAllWidgets(context)
        }
    }

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        for (id in appWidgetIds) {
            updateSingleWidget(context, appWidgetManager, id)
        }
    }

    companion object {
        const val ACTION_TOGGLE_FOCUS = "com.example.coloros17dialer.WIDGET_TOGGLE_FOCUS"

        fun refreshAllWidgets(context: Context) {
            try {
                val mgr = AppWidgetManager.getInstance(context)
                val ids = mgr.getAppWidgetIds(ComponentName(context, SlateGlassDialerWidgetProvider::class.java))
                for (id in ids) updateSingleWidget(context, mgr, id)
            } catch (_: Throwable) {
            }
        }

        private fun updateSingleWidget(context: Context, mgr: AppWidgetManager, widgetId: Int) {
            val prefs = DialerPrefs(context)
            val views = RemoteViews(context.packageName, R.layout.widget_dialer_slate)

            val focusActive = prefs.shieldProfile == ShieldProfile.FOCUS_NIGHT
            views.setTextViewText(R.id.widget_shield_title, "Khiên AI · Đã chặn ${prefs.blockedSpamCount}")
            views.setTextViewText(R.id.widget_btn_focus, if (focusActive) "Đang Tập trung" else "Tập trung")
            views.setInt(
                R.id.widget_btn_focus,
                "setBackgroundResource",
                if (focusActive) R.drawable.bg_widget_focus_on else R.drawable.bg_widget_pill_btn
            )

            // Focus toggle broadcast
            val focusPi = PendingIntent.getBroadcast(
                context,
                5001,
                Intent(context, SlateGlassDialerWidgetProvider::class.java).apply { action = ACTION_TOGGLE_FOCUS },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_btn_focus, focusPi)

            // Header tap opens main app
            val openAppPi = PendingIntent.getActivity(
                context,
                5002,
                Intent(context, MainDialerActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_shield_title, openAppPi)

            // Populate 4 quick slots: up to 4 Speed Dials, or fallback to Keypad / Missed / Contacts / Shield
            val speedDials = prefs.getAllSpeedDials().values.take(4)
            val slotIds = intArrayOf(R.id.widget_slot_1, R.id.widget_slot_2, R.id.widget_slot_3, R.id.widget_slot_4)
            val fallbackActions = listOf(
                "Bàn phím" to MainDialerActivity.ACTION_OPEN_KEYPAD,
                "Cuộc nhỡ" to MainDialerActivity.ACTION_OPEN_MISSED,
                "Danh bạ" to MainDialerActivity.ACTION_OPEN_CONTACTS,
                "Khiên AI" to MainDialerActivity.ACTION_OPEN_SHIELD
            )

            for (i in 0 until 4) {
                val sd = speedDials.getOrNull(i)
                if (sd != null) {
                    views.setTextViewText(slotIds[i], sd.name.take(9))
                    val dialPi = PendingIntent.getActivity(
                        context,
                        5100 + i,
                        Intent(context, MainDialerActivity::class.java).apply {
                            action = Intent.ACTION_DIAL
                            data = Uri.fromParts("tel", sd.normalizedNumber, null)
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                        },
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                    )
                    views.setOnClickPendingIntent(slotIds[i], dialPi)
                } else {
                    val (label, act) = fallbackActions[i]
                    views.setTextViewText(slotIds[i], label)
                    val actPi = PendingIntent.getActivity(
                        context,
                        5200 + i,
                        Intent(context, MainDialerActivity::class.java).apply {
                            action = act
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                        },
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                    )
                    views.setOnClickPendingIntent(slotIds[i], actPi)
                }
            }

            mgr.updateAppWidget(widgetId, views)
        }
    }
}
