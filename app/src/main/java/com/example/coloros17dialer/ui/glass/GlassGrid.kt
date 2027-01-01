package com.example.coloros17dialer.ui.glass

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.StateListDrawable
import android.text.TextUtils
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.example.coloros17dialer.R

/** Một tấm kính chia ô bằng vạch mảnh. Ô đang bật hoặc đang chọn nằm trên một giọt kính. */
@SuppressLint("ViewConstructor")
class GlassGrid(
    context: Context,
    private val palette: UnifiedGlassTokens.Palette,
    private val columns: Int,
    rowHeightPx: Int,
    items: List<Item>,
    radiusDp: Float = 34f,
    private val onTap: (Int) -> Unit
) : LinearLayout(context) {

    /** [icon] là hình, hoặc [big] là chữ lớn; [label] nằm bên dưới. */
    class Item(val icon: Int = 0, val big: String = "", val label: String)

    private class Cell(val box: LinearLayout, val icon: ImageView?, val big: TextView?, val label: TextView) { var on: Boolean? = null }

    private val d = resources.displayMetrics.density
    private val cells = ArrayList<Cell>()
    private val line = Paint()
    private val lineColor = if (palette.isDark) Color.argb(40, 214, 232, 244) else Color.argb(44, 71, 97, 130)
    private val accent = if (palette.isDark) palette.accentEmerald else palette.accentEmeraldDeep

    init {
        orientation = VERTICAL
        setWillNotDraw(false)
        clipChildren = false
        background = UnifiedGlassTokens.glassCard(palette, d, radiusDp = radiusDp)
        setPadding(dp(8f), dp(8f), dp(8f), dp(8f))
        items.chunked(columns).forEachIndexed { r, row ->
            val line = LinearLayout(context).apply { orientation = HORIZONTAL; clipChildren = false }
            row.forEachIndexed { c, item ->
                val index = r * columns + c
                line.addView(build(item, index), LayoutParams(0, LayoutParams.MATCH_PARENT, 1f).apply { setMargins(dp(4f), dp(4f), dp(4f), dp(4f)) })
            }
            repeat(columns - row.size) { line.addView(View(context), LayoutParams(0, 1, 1f)) }
            addView(line, LayoutParams(LayoutParams.MATCH_PARENT, rowHeightPx))
        }
    }

    private fun build(item: Item, index: Int): View {
        val icon = if (item.icon == 0) null else ImageView(context).apply {
            setImageResource(item.icon)
            scaleType = ImageView.ScaleType.FIT_CENTER
        }
        val big = if (item.big.isEmpty()) null else TextView(context).apply {
            text = item.big
            setCappedTextSize(29f)
            typeface = Typeface.create("sans-serif-light", Typeface.NORMAL)
            includeFontPadding = false
            gravity = Gravity.CENTER
        }
        val label = TextView(context).apply {
            text = item.label
            setCappedTextSize(13.5f)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            includeFontPadding = false
            gravity = Gravity.CENTER
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        val box = LinearLayout(context).apply {
            orientation = VERTICAL
            gravity = Gravity.CENTER
            contentDescription = listOf(item.big, item.label).filter { it.isNotEmpty() }.joinToString(" ")
            icon?.let { addView(it, LayoutParams(dp(26f), dp(26f))) }
            big?.let { addView(it) }
            addView(label, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply { topMargin = dp(if (big != null) 4f else 8f) })
            setOnClickListener { onTap(index) }
        }
        UnifiedGlassTokens.attachSpringPress(box)
        cells += Cell(box, icon, big, label)
        set(index, false)
        return box
    }

    fun cell(index: Int): View = cells[index].box

    /** Bật hoặc tắt một ô, kèm chữ mới nếu có. */
    fun set(index: Int, on: Boolean, text: String? = null) {
        val c = cells[index]
        if (text != null && c.label.text.toString() != text) { c.label.text = text; c.box.contentDescription = text }
        if (c.on == on) return
        c.on = on
        c.box.isSelected = on
        c.box.background = if (on) GlassKeypadView.lensDrawable(palette, d, 30f) else StateListDrawable().apply {
            setExitFadeDuration(180)
            addState(intArrayOf(android.R.attr.state_pressed), GlassKeypadView.lensDrawable(palette, d, 30f))
            addState(intArrayOf(), ColorDrawable(Color.TRANSPARENT))
        }
        c.icon?.setColorFilter(if (on) accent else palette.textPrimary)
        c.big?.setTextColor(if (on) accent else palette.textPrimary)
        c.label.setTextColor(if (on) palette.textPrimary else palette.textSecondary)
    }

    /** Chỉ một ô được chọn. */
    fun choose(index: Int) { for (i in cells.indices) set(i, i == index) }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val clear = lineColor and 0xFFFFFF
        val stops = floatArrayOf(0f, 0.16f, 0.84f, 1f)
        val cols = intArrayOf(clear, lineColor, lineColor, clear)
        val t = (0.9f * d).coerceAtLeast(1f) / 2
        for (i in 1 until childCount) {
            val y = getChildAt(i).top.toFloat()
            line.shader = LinearGradient(paddingLeft.toFloat(), 0f, (width - paddingRight).toFloat(), 0f, cols, stops, Shader.TileMode.CLAMP)
            canvas.drawRect(paddingLeft.toFloat(), y - t, (width - paddingRight).toFloat(), y + t, line)
        }
        val cw = (width - paddingLeft - paddingRight) / columns.toFloat()
        for (i in 1 until columns) {
            val x = paddingLeft + cw * i
            line.shader = LinearGradient(0f, paddingTop.toFloat(), 0f, (height - paddingBottom).toFloat(), cols, stops, Shader.TileMode.CLAMP)
            canvas.drawRect(x - t, paddingTop.toFloat(), x + t, (height - paddingBottom).toFloat(), line)
        }
    }

    private fun dp(v: Float) = (v * d).toInt()
}

/**
 * Thanh dưới cùng của mọi màn hình và bảng: nút phụ bên trái nằm trong viên kính cùng nút chính,
 * có thể thêm một nút tròn đứng riêng bên phải.
 */
@SuppressLint("ViewConstructor")
class GlassActionBar(context: Context, private val palette: UnifiedGlassTokens.Palette, private val heightDp: Float = 66f) : LinearLayout(context) {
    private val d = resources.displayMetrics.density
    val side = ImageView(context)
    val main = LinearLayout(context)
    val mainIcon = ImageView(context)
    val mainLabel = TextView(context)
    val orb = LinearLayout(context)
    val orbIcon = ImageView(context)
    val orbLabel = TextView(context)

    init {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        clipChildren = false
        val capsule = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(4f), dp(5f), dp(5f), dp(5f))
            background = UnifiedGlassTokens.glassCard(palette, d, radiusDp = heightDp / 2, isCapsuleDock = true)
        }
        side.scaleType = ImageView.ScaleType.CENTER_INSIDE
        side.setPadding(dp(15f), dp(15f), dp(15f), dp(15f))
        side.setColorFilter(palette.textPrimary)
        UnifiedGlassTokens.attachSpringPress(side)
        capsule.addView(side, LayoutParams(dp(56f), LayoutParams.MATCH_PARENT))

        main.orientation = HORIZONTAL
        main.gravity = Gravity.CENTER
        mainIcon.scaleType = ImageView.ScaleType.FIT_CENTER
        mainIcon.setColorFilter(Color.WHITE)
        main.addView(mainIcon, LayoutParams(dp(23f), dp(23f)).apply { marginEnd = dp(10f) })
        mainLabel.setCappedTextSize(17f)
        mainLabel.typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
        mainLabel.setTextColor(Color.WHITE)
        mainLabel.maxLines = 1
        mainLabel.includeFontPadding = false
        main.addView(mainLabel)
        UnifiedGlassTokens.attachSpringPress(main)
        capsule.addView(main, LayoutParams(0, LayoutParams.MATCH_PARENT, 1f))
        addView(capsule, LayoutParams(0, dp(heightDp), 1f))

        orb.orientation = VERTICAL
        orb.gravity = Gravity.CENTER
        orb.visibility = View.GONE
        orb.background = UnifiedGlassTokens.glassCard(palette, d, radiusDp = heightDp / 2, isCapsuleDock = true)
        orbIcon.scaleType = ImageView.ScaleType.FIT_CENTER
        orb.addView(orbIcon, LayoutParams(dp(23f), dp(23f)))
        orbLabel.setCappedTextSize(12f)
        orbLabel.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        orbLabel.includeFontPadding = false
        orbLabel.gravity = Gravity.CENTER
        orb.addView(orbLabel, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply { topMargin = dp(3f) })
        UnifiedGlassTokens.attachSpringPress(orb)
        addView(orb, LayoutParams(dp(heightDp), dp(heightDp)).apply { marginStart = dp(10f) })
    }

    fun side(icon: Int, desc: String, onClick: () -> Unit): GlassActionBar {
        side.setImageResource(icon)
        side.contentDescription = desc
        side.setOnClickListener { onClick() }
        return this
    }

    fun main(icon: Int, label: String, top: Int, bottom: Int, onClick: () -> Unit): GlassActionBar {
        if (icon != 0) mainIcon.setImageResource(icon)
        mainIcon.visibility = if (icon == 0) View.GONE else View.VISIBLE
        mainLabel.text = label
        main.contentDescription = label
        main.background = UnifiedGlassTokens.luminousActionButton(top, bottom, d, radiusDp = heightDp / 2 - 5f)
        main.setOnClickListener { onClick() }
        return this
    }

    fun green(icon: Int, label: String, onClick: () -> Unit) = main(icon, label, deepGreen(palette), LiquidStyle.mix(deepGreen(palette), Color.BLACK, 0.16f), onClick)
    fun red(icon: Int, label: String, onClick: () -> Unit) = main(icon, label, 0xFFE0474B.toInt(), 0xFFB52A30.toInt(), onClick)

    fun orb(icon: Int, label: String, tint: Int, onClick: () -> Unit): GlassActionBar {
        orb.visibility = View.VISIBLE
        orbIcon.setImageResource(icon)
        orbIcon.setColorFilter(tint)
        orbLabel.text = label
        orbLabel.setTextColor(tint)
        orbLabel.visibility = if (label.isEmpty()) View.GONE else View.VISIBLE
        orb.contentDescription = label
        orb.setOnClickListener { onClick() }
        return this
    }

    private fun dp(v: Float) = (v * d).toInt()

    companion object {
        /** Xanh của nút gọi: đủ đậm để chữ trắng đọc rõ trên cả nền sáng và nền tối. */
        fun deepGreen(p: UnifiedGlassTokens.Palette): Int = if (p.isDark) 0xFF0E8A60.toInt() else 0xFF07805A.toInt()
        val closeIcon: Int get() = R.drawable.ic_g_close
    }
}

/** Vòng kính có chữ cái đầu, dùng làm ảnh đại diện. */
fun letterAvatar(context: Context, palette: UnifiedGlassTokens.Palette, name: String, sizeDp: Float, tint: Int = palette.accentEmerald): TextView = TextView(context).apply {
    text = name.trim().firstOrNull()?.uppercase() ?: "?"
    gravity = Gravity.CENTER
    setTextSize(android.util.TypedValue.COMPLEX_UNIT_DIP, sizeDp * 0.38f)
    typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
    setTextColor(if (palette.isDark) LiquidStyle.mix(tint, Color.WHITE, 0.45f) else LiquidStyle.mix(tint, Color.BLACK, 0.42f))
    background = avatarGlass(palette, resources.displayMetrics.density, sizeDp / 2, tint)
}

fun avatarGlass(palette: UnifiedGlassTokens.Palette, density: Float, radiusDp: Float, tint: Int): Drawable = LiquidSurfaceDrawable(
    LiquidStyle.alpha(tint, if (palette.isDark) 0.30f else 0.26f), LiquidStyle.alpha(tint, if (palette.isDark) 0.18f else 0.16f),
    Color.WHITE, 0, radiusDp * density, density, 0.8f, LiquidStyle.alpha(tint, 0.36f), 1f, palette.isDark
)

/** Chạm ngoài thì không làm gì, nhưng vẫn nhận sự kiện để không lọt xuống lớp dưới. */
@SuppressLint("ClickableViewAccessibility")
internal fun FrameLayout.swallowTouches() { setOnTouchListener { _, e -> e.actionMasked != MotionEvent.ACTION_OUTSIDE } }
