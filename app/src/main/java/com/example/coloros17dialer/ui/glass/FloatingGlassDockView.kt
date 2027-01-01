package com.example.coloros17dialer.ui.glass

import android.content.Context
import android.widget.FrameLayout
import androidx.core.content.ContextCompat

/** Thanh 4 mục của Dialer, vẽ bằng dock kính lỏng dùng chung [LiquidDockView]. */
class FloatingGlassDockView(
    context: Context,
    palette: UnifiedGlassTokens.Palette,
    tabs: List<Pair<Int, String>>,
    backdrop: LiquidSource,
    initialTab: Int = 0,
    onTabReselected: ((Int) -> Unit)? = null,
    onTabSelected: (Int) -> Unit
) : FrameLayout(context) {

    private val dock = LiquidDockView(context).apply {
        setStyle(UnifiedGlassTokens.liquidStyle(palette))
        source = backdrop
        setTabs(tabs.map { (icon, label) -> LiquidDockView.Tab(label, ContextCompat.getDrawable(context, icon)) }, initialTab)
        onSelect = onTabSelected
        onReselect = onTabReselected
    }

    init {
        clipChildren = false
        addView(dock, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
    }

    fun selectTab(index: Int, animate: Boolean = true) = dock.select(index, animate)
}
