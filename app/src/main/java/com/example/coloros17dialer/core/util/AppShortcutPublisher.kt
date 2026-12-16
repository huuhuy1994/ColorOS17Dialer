package com.example.coloros17dialer.core.util

import android.content.Context
import android.content.Intent
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.drawable.Icon
import android.net.Uri
import com.example.coloros17dialer.R
import com.example.coloros17dialer.core.storage.DialerPrefs
import com.example.coloros17dialer.ui.MainDialerActivity

/**
 * Publishes dynamic Home Screen Long-Press App Shortcut for the user's top VIP / Speed-Dial #2 contact.
 */
object AppShortcutPublisher {

    fun refreshDynamicShortcuts(context: Context, prefs: DialerPrefs) {
        try {
            val sm = context.getSystemService(ShortcutManager::class.java) ?: return
            val topSpeed = prefs.getAllSpeedDials().values.firstOrNull()
            if (topSpeed == null) {
                sm.removeDynamicShortcuts(listOf("vip_quick_call"))
                return
            }
            val shortcut = ShortcutInfo.Builder(context, "vip_quick_call")
                .setShortLabel("Gọi ${topSpeed.name.take(10)}")
                .setLongLabel("Gọi nhanh ${topSpeed.name}")
                .setIcon(Icon.createWithResource(context, R.drawable.ic_phone_filled))
                .setIntent(
                    Intent(context, MainDialerActivity::class.java).apply {
                        action = Intent.ACTION_DIAL
                        data = Uri.fromParts("tel", topSpeed.normalizedNumber, null)
                    }
                )
                .build()
            sm.dynamicShortcuts = listOf(shortcut)
        } catch (_: Throwable) {
        }
    }
}
