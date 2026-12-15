package com.example.coloros17dialer.ui.glass

import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.Drawable
import android.os.PowerManager
import android.view.MotionEvent
import android.view.View
import android.view.animation.DecelerateInterpolator
import com.example.coloros17dialer.core.model.CallerTrustLevel
import com.example.coloros17dialer.core.model.GlassThemeMode
import com.example.coloros17dialer.core.storage.DialerPrefs
import java.util.Random
import kotlin.math.roundToInt

/**
 * True Multi-Layer Liquid Glass Engine matching the ColorOS 17 + iOS 27 + MagicOS + Pixel
 * Unified Smoked Slate Mockup:
 * - Atmospheric Smoked Slate Silk Aurora Backdrop (NO flat grey!)
 * - Sculpted Glass Cards & Keys with 42% upper glossy sheen + gradient top-edge specular bevel rim
 *   (NO harsh uniform wireframe outlines!)
 * - Soft ambient inner glow for active states & semantic caller trust badges
 * - Automatic Acrylic Frost diffusion fallback when Battery Saver disables GPU Blur
 */
object UnifiedGlassTokens {

    data class Palette(
        val isDark: Boolean,
        val bgTop: Int,
        val bgMid: Int,
        val bgBottom: Int,
        val bloomPrimary: Int,
        val bloomSecondary: Int,
        val surfaceTop: Int,
        val surfaceBottom: Int,
        val topRimBright: Int,
        val bottomRimSoft: Int,
        val upperSheen: Int,
        val dockTop: Int,
        val dockBottom: Int,
        val textPrimary: Int,
        val textSecondary: Int,
        val textMuted: Int,
        val accentCobalt: Int,
        val accentCobaltDeep: Int,
        val accentEmerald: Int,
        val accentEmeraldDeep: Int,
        val accentAmber: Int,
        val accentCoral: Int,
        val accentCoralDeep: Int,
        val blurNorm: Float
    )

    fun isDarkEffective(context: Context, prefs: DialerPrefs): Boolean = when (prefs.glassThemeMode) {
        GlassThemeMode.SMOKED_SLATE -> true
        GlassThemeMode.PORCELAIN_LIGHT -> false
        GlassThemeMode.AUTO_SYSTEM -> {
            val flags = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
            flags == Configuration.UI_MODE_NIGHT_YES
        }
    }

    fun isPowerSaveMode(context: Context): Boolean = try {
        (context.getSystemService(Context.POWER_SERVICE) as? PowerManager)?.isPowerSaveMode == true
    } catch (_: Throwable) {
        false
    }

    fun buildPalette(context: Context, prefs: DialerPrefs): Palette {
        val dark = isDarkEffective(context, prefs)
        val powerSave = isPowerSaveMode(context)
        val opNorm = (prefs.glassOpacityPct.coerceIn(20, 95) / 100f)
        val blurNorm = (prefs.glassBlurRadius.coerceIn(0, 80) / 80f)
        val acrylicBoost = if (powerSave || prefs.glassBlurRadius == 0) 20 else 0

        return if (dark) {
            val topA = (opNorm * 192f + acrylicBoost).roundToInt().coerceIn(85, 232)
            val botA = (opNorm * 165f + acrylicBoost).roundToInt().coerceIn(72, 218)
            val dockA = (opNorm * 226f + acrylicBoost).roundToInt().coerceIn(140, 246)
            Palette(
                isDark = true,
                bgTop = Color.parseColor("#0D131D"),
                bgMid = Color.parseColor("#162030"),
                bgBottom = Color.parseColor("#0D131E"),
                bloomPrimary = Color.argb(92, 68, 108, 168),
                bloomSecondary = Color.argb(62, 46, 86, 138),
                surfaceTop = Color.argb(topA, 47, 59, 80),
                surfaceBottom = Color.argb(botA, 28, 37, 52),
                topRimBright = Color.argb(115, 222, 238, 255),
                bottomRimSoft = Color.argb(24, 180, 204, 238),
                upperSheen = Color.argb((26 + blurNorm * 22).roundToInt(), 220, 238, 255),
                dockTop = Color.argb(dockA, 32, 42, 58),
                dockBottom = Color.argb(dockA, 19, 26, 38),
                textPrimary = Color.parseColor("#F8FAFC"),
                textSecondary = Color.parseColor("#9AA9BF"),
                textMuted = Color.parseColor("#6E7F99"),
                accentCobalt = Color.parseColor("#3B82F6"),
                accentCobaltDeep = Color.parseColor("#1D4ED8"),
                accentEmerald = Color.parseColor("#1CC98D"),
                accentEmeraldDeep = Color.parseColor("#0E9A6A"),
                accentAmber = Color.parseColor("#F59E0B"),
                accentCoral = Color.parseColor("#F05252"),
                accentCoralDeep = Color.parseColor("#C81E1E"),
                blurNorm = blurNorm
            )
        } else {
            val topA = (opNorm * 235f + acrylicBoost).roundToInt().coerceIn(150, 250)
            val botA = (opNorm * 215f + acrylicBoost).roundToInt().coerceIn(135, 242)
            val dockA = (opNorm * 244f + acrylicBoost).roundToInt().coerceIn(180, 252)
            Palette(
                isDark = false,
                bgTop = Color.parseColor("#EDF3FA"),
                bgMid = Color.parseColor("#DFEAFA"),
                bgBottom = Color.parseColor("#E6EFF9"),
                bloomPrimary = Color.argb(120, 148, 194, 255),
                bloomSecondary = Color.argb(85, 186, 214, 255),
                surfaceTop = Color.argb(topA, 255, 255, 255),
                surfaceBottom = Color.argb(botA, 238, 244, 253),
                topRimBright = Color.argb(230, 255, 255, 255),
                bottomRimSoft = Color.argb(65, 148, 168, 198),
                upperSheen = Color.argb(80, 255, 255, 255),
                dockTop = Color.argb(dockA, 252, 254, 255),
                dockBottom = Color.argb(dockA, 236, 243, 252),
                textPrimary = Color.parseColor("#0F172A"),
                textSecondary = Color.parseColor("#475569"),
                textMuted = Color.parseColor("#64748B"),
                accentCobalt = Color.parseColor("#2563EB"),
                accentCobaltDeep = Color.parseColor("#1D4ED8"),
                accentEmerald = Color.parseColor("#10B981"),
                accentEmeraldDeep = Color.parseColor("#059669"),
                accentAmber = Color.parseColor("#D97706"),
                accentCoral = Color.parseColor("#EF4444"),
                accentCoralDeep = Color.parseColor("#B91C1C"),
                blurNorm = blurNorm
            )
        }
    }

    fun trustAccentColor(level: CallerTrustLevel, palette: Palette): Int = when (level) {
        CallerTrustLevel.CONTACT -> palette.accentCobalt
        CallerTrustLevel.VERIFIED_UTILITY -> palette.accentEmerald
        CallerTrustLevel.NEUTRAL_UNKNOWN -> palette.textSecondary
        CallerTrustLevel.SUSPICIOUS_ANNOY -> palette.accentAmber
        CallerTrustLevel.SCAM_BLOCKED -> palette.accentCoral
    }

    fun screenBackdrop(palette: Palette, ambientTint: Int? = null): Drawable =
        SilkAuroraBackdropDrawable(palette, ambientTint)

    fun glassCard(
        palette: Palette,
        density: Float,
        radiusDp: Float = 16f,
        tintColor: Int? = null,
        tintStrength: Float = 0.22f,
        isCapsuleDock: Boolean = false
    ): Drawable = LiquidGlassSurfaceDrawable(
        palette = palette,
        density = density,
        radiusDp = radiusDp,
        tintColor = tintColor,
        tintStrength = tintStrength,
        isCapsuleDock = isCapsuleDock
    )

    fun luminousActionButton(
        topColor: Int,
        bottomColor: Int,
        density: Float,
        radiusDp: Float = 18f
    ): Drawable = LuminousPillDrawable(topColor, bottomColor, density, radiusDp)

    fun attachSpringPress(view: View) {
        view.setOnTouchListener { v, ev ->
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    v.animate().scaleX(0.955f).scaleY(0.955f).alpha(0.90f)
                        .setDuration(65L)
                        .setInterpolator(DecelerateInterpolator())
                        .start()
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    v.animate().scaleX(1f).scaleY(1f).alpha(1f)
                        .setDuration(110L)
                        .setInterpolator(DecelerateInterpolator())
                        .start()
                }
            }
            false
        }
    }

    internal fun blendColor(base: Int, overlay: Int, ratio: Float): Int {
        val inv = 1f - ratio
        val a = Color.alpha(base)
        val r = (Color.red(base) * inv + Color.red(overlay) * ratio).roundToInt().coerceIn(0, 255)
        val g = (Color.green(base) * inv + Color.green(overlay) * ratio).roundToInt().coerceIn(0, 255)
        val b = (Color.blue(base) * inv + Color.blue(overlay) * ratio).roundToInt().coerceIn(0, 255)
        return Color.argb(a, r, g, b)
    }
}

/**
 * Atmospheric Smoked Slate Silk Backdrop with soft diagonal volumetric light bloom
 * and subtle frosted micro-grain (eliminates flat grey screens & gradient banding).
 */
class SilkAuroraBackdropDrawable(
    private val palette: UnifiedGlassTokens.Palette,
    private val ambientTint: Int? = null
) : Drawable() {

    private val basePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bloomTopPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bloomDiagPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val grainPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        shader = sharedMicroGrain
        alpha = if (palette.isDark) 14 else 10
    }
    private val rect = RectF()

    override fun onBoundsChange(bounds: Rect) {
        super.onBoundsChange(bounds)
        rect.set(bounds)
        val w = bounds.width().toFloat().coerceAtLeast(1f)
        val h = bounds.height().toFloat().coerceAtLeast(1f)

        basePaint.shader = LinearGradient(
            0f, 0f, w * 0.25f, h,
            intArrayOf(palette.bgTop, palette.bgMid, palette.bgBottom),
            floatArrayOf(0f, 0.46f, 1f),
            Shader.TileMode.CLAMP
        )

        val topBloomColor = ambientTint?.let {
            Color.argb(72, Color.red(it), Color.green(it), Color.blue(it))
        } ?: palette.bloomPrimary

        bloomTopPaint.shader = RadialGradient(
            w * 0.52f, h * 0.14f, w * 0.92f,
            topBloomColor, Color.TRANSPARENT,
            Shader.TileMode.CLAMP
        )
        bloomDiagPaint.shader = RadialGradient(
            w * 0.18f, h * 0.62f, w * 0.85f,
            palette.bloomSecondary, Color.TRANSPARENT,
            Shader.TileMode.CLAMP
        )
    }

    override fun draw(canvas: Canvas) {
        if (rect.isEmpty) return
        canvas.drawRect(rect, basePaint)
        canvas.drawRect(rect, bloomTopPaint)
        canvas.drawRect(rect, bloomDiagPaint)
        canvas.drawRect(rect, grainPaint)
    }

    override fun setAlpha(alpha: Int) {}
    override fun setColorFilter(colorFilter: ColorFilter?) {}
    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.OPAQUE

    companion object {
        private val sharedMicroGrain: BitmapShader by lazy {
            val s = 96
            val bmp = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888)
            val px = IntArray(s * s)
            val rng = Random(202617L)
            for (i in px.indices) {
                val c = if (rng.nextBoolean()) 255 else 0
                px[i] = Color.argb(35 + rng.nextInt(120), c, c, c)
            }
            bmp.setPixels(px, 0, s, 0, 0, s, s)
            BitmapShader(bmp, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
        }
    }
}

/**
 * Real ColorOS 17 Liquid Glass Surface:
 * - Translucent Smoked Slate fill
 * - Curved upper 42% specular gloss reflection
 * - Gradient Bevel Rim (bright top specular edge fading softly to subtle bottom rim - NO harsh wireframe!)
 */
class LiquidGlassSurfaceDrawable(
    private val palette: UnifiedGlassTokens.Palette,
    private val density: Float,
    private val radiusDp: Float = 16f,
    private val tintColor: Int? = null,
    private val tintStrength: Float = 0.22f,
    private val isCapsuleDock: Boolean = false
) : Drawable() {

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val sheenPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = (1.15f * density).coerceAtLeast(1.3f)
    }
    private val innerGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG)

    private val rect = RectF()
    private val clipPath = Path()
    private val radiusPx = radiusDp * density

    override fun onBoundsChange(bounds: Rect) {
        super.onBoundsChange(bounds)
        val inset = rimPaint.strokeWidth * 0.55f
        rect.set(
            bounds.left + inset,
            bounds.top + inset,
            bounds.right - inset,
            bounds.bottom - inset
        )
        clipPath.reset()
        clipPath.addRoundRect(rect, radiusPx, radiusPx, Path.Direction.CW)

        val h = rect.height().coerceAtLeast(1f)
        val baseTop = if (isCapsuleDock) palette.dockTop else palette.surfaceTop
        val baseBot = if (isCapsuleDock) palette.dockBottom else palette.surfaceBottom

        val finalTop = tintColor?.let { UnifiedGlassTokens.blendColor(baseTop, it, tintStrength) } ?: baseTop
        val finalBot = tintColor?.let { UnifiedGlassTokens.blendColor(baseBot, it, tintStrength * 0.65f) } ?: baseBot

        fillPaint.shader = LinearGradient(
            0f, rect.top, 0f, rect.bottom,
            finalTop, finalBot,
            Shader.TileMode.CLAMP
        )

        sheenPaint.shader = LinearGradient(
            0f, rect.top, 0f, rect.top + h * 0.45f,
            palette.upperSheen, Color.TRANSPARENT,
            Shader.TileMode.CLAMP
        )

        val topRim = tintColor?.let {
            Color.argb(165, Color.red(it), Color.green(it), Color.blue(it))
        } ?: palette.topRimBright

        rimPaint.shader = LinearGradient(
            0f, rect.top, 0f, rect.bottom,
            intArrayOf(topRim, Color.argb(42, 200, 220, 248), palette.bottomRimSoft),
            floatArrayOf(0f, 0.38f, 1f),
            Shader.TileMode.CLAMP
        )

        if (tintColor != null) {
            innerGlowPaint.shader = RadialGradient(
                rect.centerX(), rect.top + h * 0.25f, rect.width().coerceAtLeast(h) * 0.72f,
                Color.argb(65, Color.red(tintColor), Color.green(tintColor), Color.blue(tintColor)),
                Color.TRANSPARENT,
                Shader.TileMode.CLAMP
            )
        } else {
            innerGlowPaint.shader = null
        }
    }

    override fun draw(canvas: Canvas) {
        if (rect.isEmpty) return
        val save = canvas.save()
        canvas.clipPath(clipPath)
        canvas.drawRoundRect(rect, radiusPx, radiusPx, fillPaint)
        if (innerGlowPaint.shader != null) {
            canvas.drawRect(rect, innerGlowPaint)
        }
        canvas.drawRect(rect.left, rect.top, rect.right, rect.top + rect.height() * 0.45f, sheenPaint)
        canvas.restoreToCount(save)
        canvas.drawRoundRect(rect, radiusPx, radiusPx, rimPaint)
    }

    override fun setAlpha(alpha: Int) { fillPaint.alpha = alpha }
    override fun setColorFilter(colorFilter: ColorFilter?) { fillPaint.colorFilter = colorFilter }
    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}

/**
 * Luminous Liquid Glass Action Pill (Emerald Call / Coral Decline / Coral End-Call).
 */
class LuminousPillDrawable(
    private val topColor: Int,
    private val bottomColor: Int,
    private val density: Float,
    private val radiusDp: Float = 18f
) : Drawable() {

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val sheenPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = (1.15f * density).coerceAtLeast(1.2f)
    }
    private val rect = RectF()
    private val clipPath = Path()
    private val radiusPx = radiusDp * density

    override fun onBoundsChange(bounds: Rect) {
        super.onBoundsChange(bounds)
        val inset = rimPaint.strokeWidth * 0.55f
        rect.set(bounds.left + inset, bounds.top + inset, bounds.right - inset, bounds.bottom - inset)
        clipPath.reset()
        clipPath.addRoundRect(rect, radiusPx, radiusPx, Path.Direction.CW)

        fillPaint.shader = LinearGradient(
            0f, rect.top, 0f, rect.bottom,
            topColor, bottomColor,
            Shader.TileMode.CLAMP
        )
        sheenPaint.shader = LinearGradient(
            0f, rect.top, 0f, rect.top + rect.height() * 0.48f,
            Color.argb(85, 255, 255, 255), Color.TRANSPARENT,
            Shader.TileMode.CLAMP
        )
        rimPaint.shader = LinearGradient(
            0f, rect.top, 0f, rect.bottom,
            Color.argb(155, 255, 255, 255), Color.argb(24, 255, 255, 255),
            Shader.TileMode.CLAMP
        )
    }

    override fun draw(canvas: Canvas) {
        if (rect.isEmpty) return
        val save = canvas.save()
        canvas.clipPath(clipPath)
        canvas.drawRoundRect(rect, radiusPx, radiusPx, fillPaint)
        canvas.drawRect(rect.left, rect.top, rect.right, rect.top + rect.height() * 0.48f, sheenPaint)
        canvas.restoreToCount(save)
        canvas.drawRoundRect(rect, radiusPx, radiusPx, rimPaint)
    }

    override fun setAlpha(alpha: Int) { fillPaint.alpha = alpha }
    override fun setColorFilter(colorFilter: ColorFilter?) { fillPaint.colorFilter = colorFilter }
    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}
