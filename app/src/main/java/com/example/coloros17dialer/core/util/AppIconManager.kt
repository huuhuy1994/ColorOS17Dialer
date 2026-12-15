package com.example.coloros17dialer.core.util

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import com.example.coloros17dialer.R

/**
 * 1-Tap Dynamic Launcher Icon Switcher for ColorOS 17 Dialer.
 * Supports switching seamlessly between the 3 approved Liquid Glass Phone Call Icons:
 * - SLATE   (Mẫu 2 · Slate Glass — default, matches Dark Theme & Smoked Slate Keyboard)
 * - EMERALD (Mẫu 1 · Emerald Liquid Glass — vibrant fresh emerald glass)
 * - CRYSTAL (Mẫu 3 · Dual-Layer Crystal — optical multi-layer crystal dome)
 */
enum class AppIconStyle(
    val id: String,
    val title: String,
    val subtitle: String,
    val aliasSuffix: String,
    val previewDrawableRes: Int
) {
    EMERALD(
        id = "emerald",
        title = "Emerald",
        subtitle = "Tươi mới",
        aliasSuffix = ".LauncherEmeraldGlass",
        previewDrawableRes = R.drawable.preview_icon_emerald
    ),
    SLATE(
        id = "slate",
        title = "Slate Glass",
        subtitle = "Mặc định",
        aliasSuffix = ".LauncherSlateGlass",
        previewDrawableRes = R.drawable.preview_icon_slate
    ),
    CRYSTAL(
        id = "crystal",
        title = "Crystal",
        subtitle = "Pha lê 3D",
        aliasSuffix = ".LauncherCrystalGlass",
        previewDrawableRes = R.drawable.preview_icon_crystal
    );

    companion object {
        fun fromId(id: String?): AppIconStyle =
            entries.firstOrNull { it.id == id } ?: SLATE
    }
}

object AppIconManager {

    /**
     * Enables the target launcher alias FIRST, then disables the other aliases with DONT_KILL_APP,
     * keeping MainDialerActivity (and ROLE_DIALER) 100% uninterrupted.
     */
    fun applyIconStyle(context: Context, target: AppIconStyle): Boolean {
        return try {
            val pm = context.packageManager
            val pkg = context.packageName
            val enableTarget = ComponentName(pkg, pkg + target.aliasSuffix)
            pm.setComponentEnabledSetting(
                enableTarget,
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                PackageManager.DONT_KILL_APP
            )
            for (style in AppIconStyle.entries) {
                if (style != target) {
                    val other = ComponentName(pkg, pkg + style.aliasSuffix)
                    pm.setComponentEnabledSetting(
                        other,
                        PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                        PackageManager.DONT_KILL_APP
                    )
                }
            }
            true
        } catch (_: Throwable) {
            false
        }
    }
}
