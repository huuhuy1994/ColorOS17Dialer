package com.example.coloros17dialer.ui.glass

import android.content.Context
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.RenderEffect
import android.graphics.Shader
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.PowerManager
import android.view.View
import com.example.coloros17dialer.core.model.CallerTrustLevel
import com.example.coloros17dialer.core.model.GlassThemeMode
import com.example.coloros17dialer.core.storage.DialerPrefs
import kotlin.math.roundToInt

/**
 * Unified Visual Material System across all 6 screens:
 * - Smoked Slate Silk Backdrop (#131A26 -> #1F2B3D)
 * - 16dp Squircle Liquid Glass Cards & T9 Keys (#263144 + 1px top-edge specular rim)
 * - 26dp Floating Liquid Glass Bottom Dock & Gesture Capsule
 * - Automatic Acrylic Diffusion fallback when Battery Saver disables GPU blur
 */
object UnifiedGlassTokens {

    data class Palette(
        val isDark: Boolean,
        val bgTop: Int,
        val bgBottom: Int,
        val surfaceTop: Int,
        val surfaceBottom: Int,
        val surfaceRim: Int,
        val dockBg: Int,
        val textPrimary: Int,
        val textSecondary: Int,
        val accentCobalt: Int,
        val accentEmerald: Int,
        val accentAmber: Int,
        val accentCoral: Int
    )

    fun isDarkEffective(context: Context, prefs: DialerPrefs): Boolean {
        return when (prefs.glassThemeMode) {
            GlassThemeMode.SMOKED_SLATE -> true
            GlassThemeMode.PORCELAIN_LIGHT -> false
            GlassThemeMode.AUTO_SYSTEM -> {
                val flags = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
                flags == Configuration.UI_MODE_NIGHT_YES
            }
        }
    }

    fun isPowerSaveMode(context: Context): Boolean {
        return try {
            val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
            pm?.isPowerSaveMode == true
        } catch (_: Throwable) {
            false
        }
    }

    fun buildPalette(context: Context, prefs: DialerPrefs): Palette {
        val dark = isDarkEffective(context, prefs)
        val powerSave = isPowerSaveMode(context)
        val opacityNorm = (prefs.glassOpacityPct.coerceIn(20, 95) / 100f)
        val acrylicBoost = if (powerSave || prefs.glassBlurRadius == 0) 24 else 0

        return if (dark) {
            val surfAlpha = (opacityNorm * 210f + acrylicBoost).roundToInt().coerceIn(90, 242)
            val dockAlpha = (opacityNorm * 228f + acrylicBoost).roundToInt().coerceIn(120, 248)
            Palette(
                isDark = true,
                bgTop = Color.parseColor("#131A26"),
                bgBottom = Color.parseColor("#1F2B3D"),
                surfaceTop = Color.argb(surfAlpha, 44, 56, 78),
                surfaceBottom = Color.argb(surfAlpha, 29, 38, 54),
                surfaceRim = Color.argb(88, 224, 240, 255),
                dockBg = Color.argb(dockAlpha, 26, 34, 48),
                textPrimary = Color.parseColor("#F8FAFC"),
                textSecondary = Color.parseColor("#94A3B8"),
                accentCobalt = Color.parseColor("#3B82F6"),
                accentEmerald = Color.parseColor("#10B981"),
                accentAmber = Color.parseColor("#F59E0B"),
                accentCoral = Color.parseColor("#EF4444")
            )
        } else {
            val surfAlpha = (opacityNorm * 224f + acrylicBoost).roundToInt().coerceIn(130, 248)
            val dockAlpha = (opacityNorm * 238f + acrylicBoost).roundToInt().coerceIn(150, 252)
            Palette(
                isDark = false,
                bgTop = Color.parseColor("#EEF3FA"),
                bgBottom = Color.parseColor("#DCE6F5"),
                surfaceTop = Color.argb(surfAlpha, 255, 255, 255),
                surfaceBottom = Color.argb(surfAlpha, 241, 246, 253),
                surfaceRim = Color.argb(190, 255, 255, 255),
                dockBg = Color.argb(dockAlpha, 248, 251, 255),
                textPrimary = Color.parseColor("#0F172A"),
                textSecondary = Color.parseColor("#475569"),
                accentCobalt = Color.parseColor("#2563EB"),
                accentEmerald = Color.parseColor("#059669"),
                accentAmber = Color.parseColor("#D97706"),
                accentCoral = Color.parseColor("#DC2626")
            )
        }
    }

    fun screenBackdrop(palette: Palette): GradientDrawable =
        GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(palette.bgTop, palette.bgBottom)
        )

    fun squircleGlassCard(
        palette: Palette,
        density: Float,
        radiusDp: Float = 16f,
        tintColor: Int? = null,
        activeStrokeColor: Int? = null
    ): GradientDrawable {
        val top = tintColor?.let { blendOverlay(palette.surfaceTop, it, 0.24f) } ?: palette.surfaceTop
        val bot = tintColor?.let { blendOverlay(palette.surfaceBottom, it, 0.16f) } ?: palette.surfaceBottom
        return GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(top, bot)
        ).apply {
            cornerRadius = radiusDp * density
            setStroke((1.1f * density).roundToInt().coerceAtLeast(1), activeStrokeColor ?: palette.surfaceRim)
        }
    }

    fun floatingDockCapsule(palette: Palette, density: Float, radiusDp: Float = 26f): GradientDrawable =
        GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            setColor(palette.dockBg)
            cornerRadius = radiusDp * density
            setStroke((1.1f * density).roundToInt().coerceAtLeast(1), palette.surfaceRim)
        }

    fun solidPill(fillColor: Int, density: Float, radiusDp: Float = 18f, rimColor: Int = Color.argb(90, 255, 255, 255)): GradientDrawable =
        GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            setColor(fillColor)
            cornerRadius = radiusDp * density
            setStroke((1f * density).roundToInt().coerceAtLeast(1), rimColor)
        }

    fun trustAccentColor(level: CallerTrustLevel, palette: Palette): Int = when (level) {
        CallerTrustLevel.CONTACT -> palette.accentCobalt
        CallerTrustLevel.VERIFIED_UTILITY -> palette.accentEmerald
        CallerTrustLevel.NEUTRAL_UNKNOWN -> palette.textSecondary
        CallerTrustLevel.SUSPICIOUS_ANNOY -> palette.accentAmber
        CallerTrustLevel.SCAM_BLOCKED -> palette.accentCoral
    }

    fun applyOptionalGpuBlur(view: View, blurRadius: Int, powerSave: Boolean) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            if (!powerSave && blurRadius > 0) {
                val r = (blurRadius * 0.45f).coerceIn(1f, 36f)
                view.setRenderEffect(RenderEffect.createBlurEffect(r, r, Shader.TileMode.CLAMP))
            } else {
                view.setRenderEffect(null)
            }
        }
    }

    private fun blendOverlay(base: Int, overlay: Int, ratio: Float): Int {
        val inv = 1f - ratio
        val a = Color.alpha(base)
        val r = (Color.red(base) * inv + Color.red(overlay) * ratio).roundToInt().coerceIn(0, 255)
        val g = (Color.green(base) * inv + Color.green(overlay) * ratio).roundToInt().coerceIn(0, 255)
        val b = (Color.blue(base) * inv + Color.blue(overlay) * ratio).roundToInt().coerceIn(0, 255)
        return Color.argb(a, r, g, b)
    }
}
