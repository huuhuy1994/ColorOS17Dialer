package com.example.coloros17dialer.ui.glass

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.text.TextPaint
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.accessibility.AccessibilityNodeInfo
import android.view.animation.OvershootInterpolator
import android.widget.Button
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.dynamicanimation.animation.DynamicAnimation
import kotlin.math.min

/**
 * Tấm phím số liền khối, dùng chung cho màn hình quay số và màn hình cuộc gọi.
 *
 * Phím được nhận ngay khi ngón tay chạm chứ không đợi nhấc lên. Mỗi ngón có một giọt kính riêng, nên
 * bấm hai ngón gối nhau vẫn đủ số.
 *
 * @param subs chữ phụ dưới mỗi phím. Chuỗi rỗng giữ chỗ để các số cùng hàng thẳng nhau; phím không có
 * trong bảng này thì số nằm giữa phím.
 * @param onHold giữ phím. Tham số thứ hai cho biết phím đã được gõ vào trước đó hay chưa.
 */
@SuppressLint("ViewConstructor")
class GlassKeypadView(
    context: Context,
    private val palette: UnifiedGlassTokens.Palette,
    subs: Map<Char, String>,
    private val keyHeightPx: Int,
    private val onHold: ((Char, Boolean) -> Unit)? = null,
    private val onKey: (Char) -> Unit
) : ViewGroup(context) {

    private val d = resources.displayMetrics.density
    private val pad = (8f * d).toInt()
    private val order = "123456789*0#"
    private val keys: List<Key>
    private val linePaint = Paint()
    private val lineColor =
        if (palette.isDark) Color.argb(40, 214, 232, 244) else Color.argb(46, 71, 97, 130)
    private val rowLines = ArrayList<Pair<RectF, Shader>>()

    init {
        setWillNotDraw(false)
        clipChildren = false
        background = UnifiedGlassTokens.glassCard(palette, d, radiusDp = 38f)
        keys = order.map { ch -> Key(ch, subs[ch]).also { addView(it) } }
    }

    fun setSub(ch: Char, text: String, accent: Boolean) {
        val key = keys.firstOrNull { it.ch == ch } ?: return
        if (key.sub == text && key.subAccent == accent) return
        key.sub = text
        key.subAccent = accent
        key.refreshDescription()
        key.invalidate()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val cell = (w - pad * 2) / 3
        for (k in keys) {
            k.measure(
                MeasureSpec.makeMeasureSpec(cell, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(keyHeightPx, MeasureSpec.EXACTLY)
            )
        }
        setMeasuredDimension(w, keyHeightPx * 4 + pad * 2)
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val cell = (width - pad * 2) / 3f
        keys.forEachIndexed { i, k ->
            val x = pad + (i % 3) * cell
            val y = pad + (i / 3) * keyHeightPx
            k.layout(x.toInt(), y, (x + cell).toInt(), y + keyHeightPx)
        }
        rowLines.clear()
        val side = pad + 10f * d
        val thick = (0.9f * d).coerceAtLeast(1f)
        val clear = lineColor and 0xFFFFFF
        val stops = floatArrayOf(0f, 0.14f, 0.86f, 1f)
        val cols = intArrayOf(clear, lineColor, lineColor, clear)
        for (i in 1..3) {
            val y = pad + i * keyHeightPx.toFloat()
            rowLines += RectF(side, y - thick / 2, width - side, y + thick / 2) to
                LinearGradient(side, 0f, width - side, 0f, cols, stops, Shader.TileMode.CLAMP)
        }
        for (i in 1..2) {
            val x = pad + i * cell
            rowLines += RectF(x - thick / 2, side, x + thick / 2, height - side) to
                LinearGradient(0f, side, 0f, height - side, cols, stops, Shader.TileMode.CLAMP)
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        for ((box, shader) in rowLines) {
            linePaint.shader = shader
            canvas.drawRect(box, linePaint)
        }
    }

    private inner class Key(val ch: Char, sub: String?) : View(context) {
        var sub: String = sub.orEmpty()
        var subAccent = false
        private val hasSubRow = sub != null
        private val k = min(1f, keyHeightPx / (78f * d))
        private val sp = min(resources.displayMetrics.scaledDensity, d * 1.15f)

        private val numPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 31f * sp * k
            typeface = Typeface.create("sans-serif", Typeface.NORMAL)
            textAlign = Paint.Align.CENTER
        }
        private val subPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 11.5f * sp * (0.5f + k * 0.5f)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            textAlign = Paint.Align.CENTER
        }
        private val lensBox = RectF()
        private val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (palette.isDark) Color.argb(40, 20, 32, 40) else Color.argb(90, 244, 250, 249)
            setShadowLayer(9f * d, 0f, 4f * d, if (palette.isDark) Color.argb(110, 2, 8, 14) else Color.argb(70, 56, 92, 130))
        }
        private val lens: Drawable = lensDrawable(palette, d, (keyHeightPx / d - 10f) / 2f).also { it.callback = this }

        private var lit = 0f
        private var grow = 1f
        private var held = false
        private var downX = 0f
        private var downY = 0f
        private var anim: ValueAnimator? = null
        private val slop = ViewConfiguration.get(context).scaledTouchSlop * 2
        private val dim = Runnable { fadeOut() }
        private val hold = Runnable {
            if (held) {
                held = false
                onHold?.invoke(ch, true)
            }
        }

        init {
            isClickable = true
            isFocusable = true
            isLongClickable = onHold != null
            refreshDescription()
        }

        fun refreshDescription() {
            val name = when (ch) {
                '*' -> "Sao"
                '#' -> "Thăng"
                else -> ch.toString()
            }
            val hint = when {
                onHold == null -> null
                ch == '0' -> "Nhấn giữ để nhập dấu cộng"
                ch == '*' -> "Nhấn giữ để thêm khoảng nghỉ"
                ch == '#' -> "Nhấn giữ để chờ xác nhận"
                ch == '1' -> "Nhấn giữ để gọi thư thoại"
                subAccent -> "Nhấn giữ để gọi $sub"
                else -> null
            }
            contentDescription = if (hint == null) name else "$name. $hint"
        }

        override fun verifyDrawable(who: Drawable): Boolean = who === lens || super.verifyDrawable(who)

        override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
            val inset = 5f * d
            lensBox.set(inset, inset, w - inset, h - inset)
            lens.setBounds(lensBox.left.toInt(), lensBox.top.toInt(), lensBox.right.toInt(), lensBox.bottom.toInt())
        }

        override fun onDraw(canvas: Canvas) {
            if (lit > 0f) {
                val layer = if (lit < 1f) {
                    canvas.saveLayerAlpha(-8f * d, -8f * d, width + 8f * d, height + 14f * d, (lit * 255).toInt())
                } else {
                    canvas.save()
                }
                canvas.scale(grow, grow, width / 2f, height / 2f)
                val r = lensBox.height() / 2
                canvas.drawRoundRect(lensBox, r, r, shadowPaint)
                lens.draw(canvas)
                glint(canvas)
                canvas.restoreToCount(layer)
            }
            val accent = if (palette.isDark) palette.accentEmerald else palette.accentEmeraldDeep
            numPaint.color = UnifiedGlassTokens.blendColor(palette.textPrimary, accent, lit)
            val cx = width / 2f
            val numH = numPaint.descent() - numPaint.ascent()
            // Dấu sao trong phông chữ nằm cao hơn chữ số nên hạ xuống một chút cho cân.
            val drop = if (ch == '*') 4f * d else 0f
            if (!hasSubRow) {
                canvas.drawText(ch.toString(), cx, height / 2f - (numPaint.ascent() + numPaint.descent()) / 2 + drop, numPaint)
                return
            }
            val subH = subPaint.descent() - subPaint.ascent()
            val top = (height - numH * 0.86f - subH) / 2f
            canvas.drawText(ch.toString(), cx, top - numPaint.ascent() - numH * 0.07f + drop, numPaint)
            if (sub.isNotEmpty()) {
                subPaint.color = if (subAccent) accent else palette.textSecondary
                subPaint.letterSpacing = if (subAccent || sub.length > 4) 0f else 0.08f
                val text = TextUtils.ellipsize(sub, subPaint, width - 14f * d, TextUtils.TruncateAt.END)
                canvas.drawText(text, 0, text.length, cx, top + numH * 0.86f - subPaint.ascent(), subPaint)
            }
        }

        private val glintPaint = Paint(Paint.ANTI_ALIAS_FLAG)

        /** Vệt sáng cong ở đỉnh giọt kính. */
        private fun glint(canvas: Canvas) {
            val w = lensBox.width() * 0.44f
            val x = lensBox.left + lensBox.width() * 0.17f
            val y = lensBox.top + lensBox.height() * 0.07f
            glintPaint.shader = LinearGradient(x, 0f, x + w, 0f, intArrayOf(0x00FFFFFF, if (palette.isDark) 0x8CFFFFFF.toInt() else -1, 0x00FFFFFF), null, Shader.TileMode.CLAMP)
            canvas.drawRoundRect(x, y, x + w, y + 4f * d, 2f * d, 2f * d, glintPaint)
        }

        private fun lightUp() {
            removeCallbacks(dim)
            anim?.cancel()
            lit = 1f
            if (LiquidEnv.still(context)) {
                grow = 1f
                invalidate()
                return
            }
            anim = ValueAnimator.ofFloat(0.9f, 1f).apply {
                duration = 190L
                interpolator = OvershootInterpolator(2.2f)
                addUpdateListener { grow = it.animatedValue as Float; invalidate() }
                start()
            }
            invalidate()
        }

        private fun fadeOut() {
            anim?.cancel()
            anim = ValueAnimator.ofFloat(lit, 0f).apply {
                duration = if (LiquidEnv.still(context)) 0L else 280L
                addUpdateListener { lit = it.animatedValue as Float; invalidate() }
                start()
            }
        }

        private fun release() {
            held = false
            removeCallbacks(hold)
            removeCallbacks(dim)
            postDelayed(dim, 90L)
        }

        @SuppressLint("ClickableViewAccessibility")
        override fun onTouchEvent(e: MotionEvent): Boolean {
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = e.x
                    downY = e.y
                    held = true
                    lightUp()
                    onKey(ch)
                    if (onHold != null) postDelayed(hold, ViewConfiguration.getLongPressTimeout().toLong())
                }
                MotionEvent.ACTION_MOVE ->
                    if (held && (kotlin.math.abs(e.x - downX) > slop || kotlin.math.abs(e.y - downY) > slop)) removeCallbacks(hold)
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> release()
            }
            return true
        }

        override fun performClick(): Boolean {
            super.performClick()
            lightUp()
            postDelayed(dim, 120L)
            onKey(ch)
            return true
        }

        override fun performLongClick(): Boolean {
            val act = onHold ?: return super.performLongClick()
            act(ch, false)
            return true
        }

        override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo) {
            super.onInitializeAccessibilityNodeInfo(info)
            info.className = Button::class.java.name
        }

        override fun onDetachedFromWindow() {
            super.onDetachedFromWindow()
            removeCallbacks(hold)
            removeCallbacks(dim)
            anim?.cancel()
            lit = 0f
            held = false
        }
    }

    companion object {
        /** Giọt kính sáng nằm dưới phím đang chạm. */
        fun lensDrawable(palette: UnifiedGlassTokens.Palette, density: Float, radiusDp: Float): Drawable =
            LiquidSurfaceDrawable(
                if (palette.isDark) Color.argb(62, 226, 244, 240) else Color.argb(214, 255, 255, 255),
                if (palette.isDark) Color.argb(40, 70, 190, 150) else Color.argb(150, 226, 250, 240),
                Color.WHITE, 0, radiusDp * density, density, 1.2f,
                LiquidStyle.alpha(palette.accentEmerald, if (palette.isDark) 0.62f else 0.40f), 1.7f, palette.isDark
            )

        /** Chiều cao phím theo màn hình, để màn hình thấp vẫn đủ chỗ cho số và danh sách phía trên. */
        fun keyHeightPx(context: Context): Int {
            val c = context.resources.configuration
            return ((c.screenHeightDp * 0.092f).coerceIn(54f, 78f) * context.resources.displayMetrics.density).toInt()
        }
    }
}

/** Cỡ chữ theo cài đặt của máy nhưng không quá 1,15 lần, để chữ trong nút kính không bị cắt. */
fun TextView.setCappedTextSize(sp: Float) {
    val m = resources.displayMetrics
    setTextSize(TypedValue.COMPLEX_UNIT_PX, sp * min(m.scaledDensity, m.density * 1.15f))
}

/** Chạy [onDown] ngay khi chạm, giữ lâu thì chạy [onHold]. Trình đọc màn hình vẫn dùng như nút thường. */
@SuppressLint("ClickableViewAccessibility")
fun View.instantPress(onHold: (() -> Unit)? = null, onDown: () -> Unit) {
    val hold = Runnable { onHold?.invoke() }
    isClickable = true
    setOnClickListener { onDown() }
    if (onHold != null) setOnLongClickListener { onHold(); true }
    setOnTouchListener { v, e ->
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                UnifiedGlassTokens.springTo(v, DynamicAnimation.SCALE_X, 0.94f, 900f, 0.7f)
                UnifiedGlassTokens.springTo(v, DynamicAnimation.SCALE_Y, 0.94f, 900f, 0.7f)
                onDown()
                if (onHold != null) v.postDelayed(hold, ViewConfiguration.getLongPressTimeout().toLong())
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                v.removeCallbacks(hold)
                UnifiedGlassTokens.springTo(v, DynamicAnimation.SCALE_X, 1f, 900f, 0.7f)
                UnifiedGlassTokens.springTo(v, DynamicAnimation.SCALE_Y, 1f, 900f, 0.7f)
            }
        }
        true
    }
}

/** Nút tròn bằng kính, nhãn nằm bên dưới. */
@SuppressLint("ViewConstructor")
class RoundGlassAction(
    context: Context,
    private val palette: UnifiedGlassTokens.Palette,
    iconRes: Int,
    label: String,
    private val idleTint: Int,
    onClick: () -> Unit
) : LinearLayout(context) {
    private val d = resources.displayMetrics.density
    private val disc = FrameLayout(context)
    private val icon = ImageView(context)
    private val caption = TextView(context)
    private var on: Boolean? = null

    init {
        orientation = VERTICAL
        gravity = Gravity.CENTER_HORIZONTAL
        icon.setImageResource(iconRes)
        icon.scaleType = ImageView.ScaleType.FIT_CENTER
        disc.addView(icon, FrameLayout.LayoutParams((23 * d).toInt(), (23 * d).toInt(), Gravity.CENTER))
        addView(disc, LayoutParams((56 * d).toInt(), (56 * d).toInt()))
        caption.setCappedTextSize(13f)
        caption.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        caption.setTextColor(palette.textPrimary)
        caption.gravity = Gravity.CENTER
        caption.maxLines = 1
        caption.includeFontPadding = false
        caption.importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        addView(caption, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply { topMargin = (7 * d).toInt() })
        setState(false, label)
        setOnClickListener { onClick() }
        UnifiedGlassTokens.attachSpringPress(this)
    }

    fun setState(active: Boolean, label: String) {
        if (caption.text.toString() != label) {
            caption.text = label
            contentDescription = label
        }
        if (on == active) return
        on = active
        val accent = if (palette.isDark) palette.accentEmerald else palette.accentEmeraldDeep
        disc.background = UnifiedGlassTokens.glassCard(
            palette, d, radiusDp = 28f, tintColor = if (active) accent else null, tintStrength = 0.34f
        )
        icon.setColorFilter(if (active) accent else idleTint)
        isSelected = active
    }
}
