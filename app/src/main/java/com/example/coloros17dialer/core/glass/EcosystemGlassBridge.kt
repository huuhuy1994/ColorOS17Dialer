package com.example.coloros17dialer.core.glass

import android.graphics.Color
import com.example.coloros17dialer.core.model.GlassThemeMode
import com.example.coloros17dialer.core.storage.DialerPrefs
import org.json.JSONObject

/**
 * Pure-Kotlin Ecosystem Glass Bridge between ColorOS 17 Dialer and ColorOS 17 Liquid Glass Keyboard.
 * Parses, validates, and applies shared glass parameters (panelOpacityPct, glassBlurRadius,
 * borderGlowPct, glassThemeMode, and customAccentColor) from a shared JSON config payload.
 */
object EcosystemGlassBridge {

    data class GlassSyncSnapshot(
        val themeMode: GlassThemeMode,
        val panelOpacityPct: Int,
        val glassBlurRadius: Int,
        val borderGlowPct: Int,
        val accentHex: String?
    )

    fun parseSharedGlassJson(jsonText: String): GlassSyncSnapshot? {
        return try {
            val root = JSONObject(jsonText.trim())
            val themeId = root.optString("themeId", root.optString("glass_theme_mode", "smoked_slate")).lowercase()
            val mode = when {
                themeId.contains("light") || themeId.contains("porcelain") || themeId.contains("sáng") ->
                    GlassThemeMode.PORCELAIN_LIGHT
                themeId.contains("auto") || themeId.contains("tự động") ->
                    GlassThemeMode.AUTO_SYSTEM
                else -> GlassThemeMode.SMOKED_SLATE
            }

            val rawOpacity = when {
                root.has("panelOpacityPct") -> root.optInt("panelOpacityPct", 74)
                root.has("keyOpacityPct") -> root.optInt("keyOpacityPct", 74)
                root.has("glass_opacity_pct") -> root.optInt("glass_opacity_pct", 74)
                else -> 74
            }.coerceIn(20, 95)

            val rawBlur = when {
                root.has("glassBlurRadius") -> root.optInt("glassBlurRadius", 42)
                root.has("blurRadius") -> root.optInt("blurRadius", 42)
                root.has("glass_blur_radius") -> root.optInt("glass_blur_radius", 42)
                else -> 42
            }.coerceIn(0, 80)

            val rawGlow = when {
                root.has("borderGlowPct") -> root.optInt("borderGlowPct", 65)
                root.has("glow_pct") -> root.optInt("glow_pct", 65)
                else -> 65
            }.coerceIn(0, 100)

            val accentStr = root.optString("accentHex", root.optString("customAccentHex", "")).trim()
            val validAccent = if (accentStr.isNotEmpty() && isValidHexColor(accentStr)) accentStr else null

            GlassSyncSnapshot(
                themeMode = mode,
                panelOpacityPct = rawOpacity,
                glassBlurRadius = rawBlur,
                borderGlowPct = rawGlow,
                accentHex = validAccent
            )
        } catch (_: Throwable) {
            null
        }
    }

    fun isValidHexColor(hex: String): Boolean {
        return try {
            Color.parseColor(hex)
            true
        } catch (_: Throwable) {
            false
        }
    }

    fun applyToPrefs(prefs: DialerPrefs, snapshot: GlassSyncSnapshot) {
        prefs.glassThemeMode = snapshot.themeMode
        prefs.glassOpacityPct = snapshot.panelOpacityPct
        prefs.glassBlurRadius = snapshot.glassBlurRadius
        prefs.ecosystemBorderGlowPct = snapshot.borderGlowPct
        if (snapshot.accentHex != null) {
            prefs.ecosystemAccentHex = snapshot.accentHex
        }
    }

    fun exportSharedGlassJson(prefs: DialerPrefs): String {
        val obj = JSONObject()
        obj.put("source", "ColorOS17Dialer")
        obj.put("themeId", prefs.glassThemeMode.id)
        obj.put("panelOpacityPct", prefs.glassOpacityPct)
        obj.put("keyOpacityPct", prefs.glassOpacityPct)
        obj.put("glassBlurRadius", prefs.glassBlurRadius)
        obj.put("borderGlowPct", prefs.ecosystemBorderGlowPct)
        prefs.ecosystemAccentHex?.let { obj.put("accentHex", it) }
        return obj.toString(2)
    }
}
