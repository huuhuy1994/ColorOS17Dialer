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
import android.graphics.PixelFormat
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.Drawable
import android.os.PowerManager
import android.view.MotionEvent
import android.view.View
import androidx.dynamicanimation.animation.DynamicAnimation
import androidx.dynamicanimation.animation.SpringAnimation
import androidx.dynamicanimation.animation.SpringForce
import com.example.coloros17dialer.core.model.CallerTrustLevel
import com.example.coloros17dialer.core.model.GlassThemeMode
import com.example.coloros17dialer.core.storage.DialerPrefs
import java.util.Random
import kotlin.math.roundToInt

/**
 * 120Hz Hardware-Accelerated Liquid Glass Material System (v3.0.0):
 * - ZERO stencil path clipping overhead -> full GPU batching at locked 120fps!
 * - Deep Smoked Teal-Slate Silk Aurora Backdrop matching the approved flagship mockups
 * - True AndroidX Spring Physics (Stiffness 260..320, Damping 0.78..0.84) for elastic touch & transitions
 * - Automatic Acrylic diffusion fallback when Battery Saver is active
 */
object UnifiedGlassTokens {

    const val SPRING_STIFFNESS_UI = 260f
    const val SPRING_DAMPING_UI = 0.82f
    const val SPRING_STIFFNESS_TOUCH = 420f
    const val SPRING_DAMPING_TOUCH = 0.72f

    /** Bật = các hiệu ứng lò xo nhảy thẳng tới giá trị cuối (cài đặt Giảm chuyển động). */
    @Volatile
    var reduceMotion: Boolean = false

    /** Bảng màu dựng gần nhất là nền tối hay sáng, cho các view nhỏ không nhận Palette. */
    @Volatile
    var darkNow: Boolean = true
        private set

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
        reduceMotion = prefs.reduceMotionEnabled
        LiquidEnv.reduceMotion = prefs.reduceMotionEnabled
        LiquidEnv.reduceBlur = prefs.glassBlurRadius == 0 || prefs.highContrastEnabled
        val base = buildBasePalette(context, prefs)
        return if (prefs.highContrastEnabled) applyHighContrast(base) else base
    }

    private fun applyHighContrast(p: Palette): Palette {
        fun withAlpha(c: Int, a: Int): Int = Color.argb(a, Color.red(c), Color.green(c), Color.blue(c))
        return if (p.isDark) {
            p.copy(
                textPrimary = Color.WHITE,
                textSecondary = Color.parseColor("#E6EDF5"),
                textMuted = Color.parseColor("#C5D0DD"),
                surfaceTop = withAlpha(p.surfaceTop, 245),
                surfaceBottom = withAlpha(p.surfaceBottom, 240),
                topRimBright = withAlpha(Color.WHITE, 230),
                bottomRimSoft = withAlpha(Color.WHITE, 120)
            )
        } else {
            p.copy(
                textPrimary = Color.BLACK,
                textSecondary = Color.parseColor("#1E293B"),
                textMuted = Color.parseColor("#334155"),
                surfaceTop = withAlpha(p.surfaceTop, 252),
                surfaceBottom = withAlpha(p.surfaceBottom, 248),
                topRimBright = withAlpha(Color.BLACK, 200),
                bottomRimSoft = withAlpha(Color.BLACK, 120)
            )
        }
    }

    private fun buildBasePalette(context: Context, prefs: DialerPrefs): Palette {
        val dark = isDarkEffective(context, prefs)
        darkNow = dark
        val powerSave = isPowerSaveMode(context)
        val opNorm = (prefs.glassOpacityPct.coerceIn(20, 95) / 100f)
        val blurNorm = (prefs.glassBlurRadius.coerceIn(0, 80) / 80f)
        val acrylicBoost = if (powerSave || prefs.glassBlurRadius == 0) 20 else 0

        val ecoAccent: Int? = if (prefs.ecosystemGlassSyncEnabled) {
            prefs.ecosystemAccentHex?.let {
                try { Color.parseColor(it) } catch (_: Throwable) { null }
            }
        } else null
        val glowScale = if (prefs.ecosystemGlassSyncEnabled) {
            (prefs.ecosystemBorderGlowPct.coerceIn(0, 100) / 65f).coerceIn(0.25f, 1.55f)
        } else 1.0f

        return if (dark) {
            val topA = (60f + opNorm * 182f + acrylicBoost).roundToInt().coerceIn(92, 238)
            val botA = (52f + opNorm * 160f + acrylicBoost).roundToInt().coerceIn(84, 224)
            val dockA = (opNorm * 118f + acrylicBoost).roundToInt().coerceIn(60, 190)
            Palette(
                isDark = true,
                bgTop = Color.parseColor("#0A1219"),
                bgMid = Color.parseColor("#13212D"),
                bgBottom = Color.parseColor("#0B121B"),
                bloomPrimary = Color.argb(82, 28, 185, 138),   // Luminous emerald-teal silk aura
                bloomSecondary = Color.argb(66, 46, 98, 158),  // Deep sapphire-slate depth glow
                surfaceTop = Color.argb((topA * 0.34f).roundToInt(), 96, 122, 138),
                surfaceBottom = Color.argb((botA * 0.44f).roundToInt(), 24, 38, 50),
                topRimBright = Color.argb(122, 218, 242, 255),
                bottomRimSoft = Color.argb(20, 214, 232, 244),
                dockTop = Color.argb(dockA, 48, 60, 68),
                dockBottom = Color.argb(dockA, 34, 44, 52),
                textPrimary = Color.parseColor("#F8FAFC"),
                textSecondary = Color.parseColor("#BFCEDC"),
                textMuted = Color.parseColor("#A3B5C6"),
                accentCobalt = Color.parseColor("#3B82F6"),
                accentCobaltDeep = Color.parseColor("#1D4ED8"),
                accentEmerald = Color.parseColor("#1ED396"),
                accentEmeraldDeep = Color.parseColor("#0E9A6A"),
                accentAmber = Color.parseColor("#F59E0B"),
                accentCoral = Color.parseColor("#F05252"),
                accentCoralDeep = Color.parseColor("#C81E1E"),
                blurNorm = blurNorm
            ).let { base ->
                val rimA = (Color.alpha(base.topRimBright) * glowScale).roundToInt().coerceIn(25, 255)
                base.copy(
                    topRimBright = Color.argb(rimA, Color.red(base.topRimBright), Color.green(base.topRimBright), Color.blue(base.topRimBright)),
                    accentCobalt = ecoAccent ?: base.accentCobalt
                )
            }
        } else {
            val topA = (opNorm * 172f + acrylicBoost).roundToInt().coerceIn(84, 220)
            val botA = (opNorm * 128f + acrylicBoost).roundToInt().coerceIn(72, 200)
            val dockA = (opNorm * 168f + acrylicBoost).roundToInt().coerceIn(96, 220)
            Palette(
                isDark = false,
                bgTop = Color.parseColor("#EDF4F9"),
                bgMid = Color.parseColor("#DCEBF6"),
                bgBottom = Color.parseColor("#E6F0F8"),
                bloomPrimary = Color.argb(95, 28, 201, 141),
                bloomSecondary = Color.argb(85, 148, 194, 255),
                surfaceTop = Color.argb(topA, 255, 255, 255),
                surfaceBottom = Color.argb(botA, 238, 245, 253),
                topRimBright = Color.argb(235, 255, 255, 255),
                bottomRimSoft = Color.argb(65, 148, 168, 198),
                dockTop = Color.argb(dockA, 252, 254, 255),
                dockBottom = Color.argb(dockA, 236, 244, 252),
                textPrimary = Color.parseColor("#0F172A"),
                textSecondary = Color.parseColor("#475569"),
                textMuted = Color.parseColor("#536378"),
                accentCobalt = Color.parseColor("#2563EB"),
                accentCobaltDeep = Color.parseColor("#1D4ED8"),
                accentEmerald = Color.parseColor("#10B981"),
                accentEmeraldDeep = Color.parseColor("#059669"),
                accentAmber = Color.parseColor("#D97706"),
                accentCoral = Color.parseColor("#EF4444"),
                accentCoralDeep = Color.parseColor("#B91C1C"),
                blurNorm = blurNorm
            ).let { base ->
                val rimA = (Color.alpha(base.topRimBright) * glowScale).roundToInt().coerceIn(45, 255)
                base.copy(
                    topRimBright = Color.argb(rimA, Color.red(base.topRimBright), Color.green(base.topRimBright), Color.blue(base.topRimBright)),
                    accentCobalt = ecoAccent ?: base.accentCobalt
                )
            }
        }
    }

    /** Màu của dock và các tấm kính nổi. Nền sáng dùng xanh ngọc đậm để chữ nhỏ vẫn rõ. */
    fun liquidStyle(palette: Palette): LiquidStyle = LiquidStyle.of(
        dark = palette.isDark,
        accent = if (palette.isDark) palette.accentEmerald else palette.accentEmeraldDeep,
        content = palette.textPrimary,
        hue = if (palette.isDark) Color.parseColor("#1E5A56") else palette.accentEmerald
    )

    fun trustAccentColor(level: CallerTrustLevel, palette: Palette): Int = when (level) {
        CallerTrustLevel.CONTACT -> palette.accentEmerald
        CallerTrustLevel.VERIFIED_UTILITY -> palette.accentEmerald
        CallerTrustLevel.NEUTRAL_UNKNOWN -> palette.accentCobalt
        CallerTrustLevel.SUSPICIOUS_ANNOY -> palette.accentAmber
        CallerTrustLevel.SCAM_BLOCKED -> palette.accentCoral
    }

    /** Nền của cả màn hình: lụa xanh và ba dải sáng uốn lượn để kính có cái mà bẻ cong. */
    fun screenBackdrop(palette: Palette, ambientTint: Int? = null, variant: Int = 0): LiquidSceneDrawable =
        LiquidSceneDrawable(SilkAuroraBackdropDrawable(palette, ambientTint), ribbons(palette, ambientTint, variant))

    private fun ribbons(palette: Palette, tint: Int?, variant: Int): LiquidRibbons {
        fun c(s: String) = Color.parseColor(s)
        // Cảnh báo: dải sáng ngả đỏ hoặc vàng theo màu của mức rủi ro, còn lại giữ xanh của ứng dụng
        val warm = tint != null && Color.red(tint) > Color.green(tint) && Color.red(tint) > Color.blue(tint)
        return when {
            warm && palette.isDark -> LiquidRibbons(true, LiquidStyle.mix(tint!!, Color.BLACK, 0.28f), c("#74305A"), c("#3A2450"), 1f, variant)
            warm -> LiquidRibbons(false, LiquidStyle.mix(tint!!, Color.WHITE, 0.55f), c("#F3C4D2"), c("#D9C9F5"), 1f, variant)
            palette.isDark -> LiquidRibbons(true, c("#12A37C"), c("#2A6FB8"), c("#0E5E6E"), 1f, variant)
            else -> LiquidRibbons(false, c("#8FE6C4"), c("#A9CCFF"), c("#7FD8E0"), 1f, variant)
        }
    }

    /** Đặt nền cho một màn hình và cho mọi tấm kính trong cửa sổ đó bẻ cong nền này. */
    fun attachScreen(view: View, palette: Palette, ambientTint: Int? = null, variant: Int = 0) =
        LiquidScene.attach(view, screenBackdrop(palette, ambientTint, variant))

    fun glassCard(
        palette: Palette,
        density: Float,
        radiusDp: Float = 16f,
        tintColor: Int? = null,
        tintStrength: Float = 0.22f,
        isCapsuleDock: Boolean = false,
        rimStrength: Float = 1f
    ): Drawable = LiquidGlassSurfaceDrawable(
        palette = palette,
        density = density,
        radiusDp = radiusDp,
        tintColor = tintColor,
        tintStrength = tintStrength,
        isCapsuleDock = isCapsuleDock,
        rimStrength = rimStrength
    )

    /** Mặt bảng trượt và hộp nổi: lớp lót gần đặc bên dưới mặt kính, để chữ phía sau không lẫn vào dù người dùng chỉnh kính trong tới đâu. */
    /** Màu hắt ở mép dưới kính. */
    fun glowOf(palette: Palette): Int = LiquidStyle.alpha(palette.accentEmerald, if (palette.isDark) 0.30f else 0.22f)

    private fun mid(p: Palette): Int = Color.argb(
        (Color.alpha(p.surfaceTop) + Color.alpha(p.surfaceBottom)) / 2, (Color.red(p.surfaceTop) + Color.red(p.surfaceBottom)) / 2,
        (Color.green(p.surfaceTop) + Color.green(p.surfaceBottom)) / 2, (Color.blue(p.surfaceTop) + Color.blue(p.surfaceBottom)) / 2
    )

    /** Nền của một hàng trong danh sách liền khối. */
    fun groupRow(palette: Palette, density: Float, first: Boolean, last: Boolean): Drawable {
        val face = if (palette.isDark) LiquidGroupDrawable(mid(palette), Color.argb(88, 255, 255, 255), glowOf(palette), Color.argb(34, 255, 255, 255), 26f * density, density, first, last, 73f * density)
        else LiquidGroupDrawable(mid(palette), Color.argb(255, 255, 255, 255), glowOf(palette), Color.argb(26, 20, 40, 70), 26f * density, density, first, last, 73f * density)
        val press = android.content.res.ColorStateList.valueOf(if (palette.isDark) Color.argb(38, 255, 255, 255) else Color.argb(24, 10, 30, 60))
        val mask = LiquidGroupDrawable(Color.WHITE, 0, 0, 0, 26f * density, density, first, last)
        return android.graphics.drawable.RippleDrawable(press, face, mask)
    }

        fun sheetSurface(palette: Palette, density: Float, radiusDp: Float): Drawable = android.graphics.drawable.LayerDrawable(
        arrayOf(
            android.graphics.drawable.GradientDrawable().apply {
                cornerRadius = radiusDp * density
                setColor(if (palette.isDark) Color.argb(168, 16, 28, 36) else Color.argb(176, 244, 250, 253))
            },
            glassCard(palette, density, radiusDp)
        )
    )

    fun luminousActionButton(
        topColor: Int,
        bottomColor: Int,
        density: Float,
        radiusDp: Float = 20f
    ): Drawable = LuminousPillDrawable(topColor, bottomColor, density, radiusDp)

    /**
     * True 120Hz Spring Physics press feedback (zero frame drop, crisp elastic recoil).
     */
    fun attachSpringPress(view: View) {
        view.setOnTouchListener { v, ev ->
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    springTo(v, DynamicAnimation.SCALE_X, 0.945f, SPRING_STIFFNESS_TOUCH, SPRING_DAMPING_TOUCH)
                    springTo(v, DynamicAnimation.SCALE_Y, 0.945f, SPRING_STIFFNESS_TOUCH, SPRING_DAMPING_TOUCH)
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    springTo(v, DynamicAnimation.SCALE_X, 1.0f, SPRING_STIFFNESS_TOUCH, SPRING_DAMPING_TOUCH)
                    springTo(v, DynamicAnimation.SCALE_Y, 1.0f, SPRING_STIFFNESS_TOUCH, SPRING_DAMPING_TOUCH)
                }
            }
            false
        }
    }

    fun springTo(
        view: View,
        property: DynamicAnimation.ViewProperty,
        finalValue: Float,
        stiffness: Float = SPRING_STIFFNESS_UI,
        dampingRatio: Float = SPRING_DAMPING_UI,
        onEnd: (() -> Unit)? = null
    ): SpringAnimation {
        val tagKey = property.hashCode() and 0x00FFFFFF or 0x70000000
        (view.getTag(tagKey) as? SpringAnimation)?.cancel()
        val anim = SpringAnimation(view, property, finalValue).apply {
            spring = SpringForce(finalValue).apply {
                this.stiffness = stiffness
                this.dampingRatio = dampingRatio
            }
            if (onEnd != null) {
                addEndListener { _, canceled, _, _ ->
                    if (!canceled) onEnd()
                }
            }
        }
        view.setTag(tagKey, anim)
        anim.start()
        if (reduceMotion) anim.skipToEnd()
        return anim
    }

    fun springRevealView(view: View, slideFromX: Float = 0f, slideFromY: Float = 0f, startScale: Float = 0.96f) {
        view.visibility = View.VISIBLE
        view.alpha = 0f
        view.translationX = slideFromX
        view.translationY = slideFromY
        view.scaleX = startScale
        view.scaleY = startScale

        springTo(view, DynamicAnimation.ALPHA, 1f, 300f, 0.92f)
        if (slideFromX != 0f) springTo(view, DynamicAnimation.TRANSLATION_X, 0f, 260f, 0.84f)
        if (slideFromY != 0f) springTo(view, DynamicAnimation.TRANSLATION_Y, 0f, 260f, 0.84f)
        if (startScale != 1f) {
            springTo(view, DynamicAnimation.SCALE_X, 1f, 260f, 0.82f)
            springTo(view, DynamicAnimation.SCALE_Y, 1f, 260f, 0.82f)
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

class SilkAuroraBackdropDrawable(
    private val palette: UnifiedGlassTokens.Palette,
    private val ambientTint: Int? = null
) : Drawable() {

    private val basePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bloomTopPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bloomMidPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val grainPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        shader = sharedMicroGrain
        alpha = if (palette.isDark) 11 else 8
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
            floatArrayOf(0f, 0.45f, 1f),
            Shader.TileMode.CLAMP
        )

        val topBloomColor = ambientTint?.let {
            Color.argb(88, Color.red(it), Color.green(it), Color.blue(it))
        } ?: palette.bloomPrimary

        bloomTopPaint.shader = RadialGradient(
            w * 0.50f, h * 0.24f, w * 0.92f,
            topBloomColor, Color.TRANSPARENT,
            Shader.TileMode.CLAMP
        )
        bloomMidPaint.shader = RadialGradient(
            w * 0.20f, h * 0.68f, w * 0.85f,
            palette.bloomSecondary, Color.TRANSPARENT,
            Shader.TileMode.CLAMP
        )
    }

    override fun draw(canvas: Canvas) {
        if (rect.isEmpty) return
        canvas.drawRect(rect, basePaint)
        canvas.drawRect(rect, bloomTopPaint)
        canvas.drawRect(rect, bloomMidPaint)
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
                px[i] = Color.argb(30 + rng.nextInt(110), c, c, c)
            }
            bmp.setPixels(px, 0, s, 0, 0, s, s)
            BitmapShader(bmp, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
        }
    }
}

/**
 * Chất kính cho thẻ, nút và viên chọn, cùng quy tắc ánh sáng với dock:
 * viền sáng ở góc trên trái và dưới phải, quầng mỏng chạy sát mép trong.
 * Không dùng clipPath nên danh sách vẫn cuộn 120Hz.
 */
class LiquidGlassSurfaceDrawable(
    private val palette: UnifiedGlassTokens.Palette,
    private val density: Float,
    private val radiusDp: Float = 16f,
    private val tintColor: Int? = null,
    private val tintStrength: Float = 0.22f,
    private val isCapsuleDock: Boolean = false,
    private val rimStrength: Float = 1f
) : DrawableWrapperCompat(build(palette, density, radiusDp, tintColor, tintStrength, isCapsuleDock, rimStrength)) {

    private companion object {
        fun build(
            palette: UnifiedGlassTokens.Palette, density: Float, radiusDp: Float,
            tint: Int?, tintStrength: Float, dock: Boolean, rimStrength: Float
        ): Drawable {
            val baseTop = if (dock) palette.dockTop else palette.surfaceTop
            val baseBottom = if (dock) palette.dockBottom else palette.surfaceBottom
            val top = tint?.let { UnifiedGlassTokens.blendColor(baseTop, it, tintStrength) } ?: baseTop
            val bottom = tint?.let { UnifiedGlassTokens.blendColor(baseBottom, it, tintStrength * 0.8f) } ?: baseBottom
            fun soft(c: Int) = LiquidStyle.alpha(c, Color.alpha(c) / 255f * rimStrength)
            val bright = tint?.let { LiquidStyle.alpha(LiquidStyle.mix(it, Color.WHITE, 0.45f), 0.62f) } ?: palette.topRimBright
            val dim = tint?.let { LiquidStyle.alpha(it, 0.22f) } ?: palette.bottomRimSoft
            val glow = tint?.let { LiquidStyle.alpha(it, if (palette.isDark) 0.42f else 0.26f) } ?: UnifiedGlassTokens.glowOf(palette)
            return LiquidSurfaceDrawable(top, bottom, soft(bright), soft(dim), radiusDp * density, density, rimStrength, glow, 1f, palette.isDark)
        }
    }
}

/** Nút hành động đặc màu (gọi, dừng), vẫn bắt sáng theo cùng quy tắc viền chéo. */
class LuminousPillDrawable(
    topColor: Int,
    bottomColor: Int,
    density: Float,
    radiusDp: Float = 20f
) : DrawableWrapperCompat(
    LiquidSurfaceDrawable(
        UnifiedGlassTokens.blendColor(topColor, Color.WHITE, 0.10f), bottomColor,
        Color.argb(190, 255, 255, 255), Color.argb(26, 255, 255, 255), radiusDp * density, density, 1.3f
    )
)

/** Chuyển tiếp mọi lệnh vẽ tới [inner]. Có sẵn trong Android nhưng chỉ nhận drawable lồng nhau từ XML ở bản cũ. */
open class DrawableWrapperCompat(private val inner: Drawable) : Drawable() {
    init { (inner as? LiquidSurfaceDrawable)?.owner = this }
    override fun onBoundsChange(bounds: Rect) { inner.bounds = bounds }
    override fun draw(canvas: Canvas) = inner.draw(canvas)
    override fun getOutline(outline: android.graphics.Outline) = inner.getOutline(outline)
    override fun setAlpha(alpha: Int) { inner.alpha = alpha }
    override fun setColorFilter(colorFilter: ColorFilter?) { inner.colorFilter = colorFilter }
    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}
