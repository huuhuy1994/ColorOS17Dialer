package com.example.coloros17dialer.ui.adapter

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.view.HapticFeedbackConstants
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.RecyclerView
import com.example.coloros17dialer.R
import com.example.coloros17dialer.core.model.GroupedRecentCall
import com.example.coloros17dialer.ui.glass.UnifiedGlassTokens
import kotlin.math.abs

/**
 * 120Hz Interactive Swipe Actions for Call Log rows:
 * - Swipe Right -> Luminous Emerald Glass reveal -> Instant Call (using Smart Dual-SIM Memory)
 * - Swipe Left  -> Luminous Cobalt Glass reveal  -> Instant 1-Tap Zalo Chat (or SMS fallback)
 */
class CallLogSwipeHelper(
    context: Context,
    private val palette: UnifiedGlassTokens.Palette,
    private val isEnabledProvider: () -> Boolean,
    private val itemAt: (Int) -> GroupedRecentCall?,
    private val onSwipeCall: (GroupedRecentCall) -> Unit,
    private val onSwipeZalo: (GroupedRecentCall) -> Unit
) : ItemTouchHelper.SimpleCallback(0, ItemTouchHelper.LEFT or ItemTouchHelper.RIGHT) {

    private val d = context.resources.displayMetrics.density
    private val callIcon = ContextCompat.getDrawable(context, R.drawable.ic_phone_filled)?.mutate()?.apply { setTint(Color.WHITE) }
    private val zaloIcon = ContextCompat.getDrawable(context, R.drawable.ic_zalo_chat)?.mutate()?.apply { setTint(Color.WHITE) }

    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = 13f * d
        typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
    }
    private val rect = RectF()
    private var didTickHaptic = false

    override fun isItemViewSwipeEnabled(): Boolean = isEnabledProvider()

    override fun getSwipeThreshold(viewHolder: RecyclerView.ViewHolder): Float = 0.34f

    override fun onMove(
        recyclerView: RecyclerView,
        viewHolder: RecyclerView.ViewHolder,
        target: RecyclerView.ViewHolder
    ): Boolean = false

    override fun onSwiped(viewHolder: RecyclerView.ViewHolder, direction: Int) {
        val pos = viewHolder.bindingAdapterPosition
        if (pos == RecyclerView.NO_POSITION) return
        val group = itemAt(pos)
        // Reset row smoothly back to resting position
        viewHolder.itemView.parent?.let { p ->
            (p as? RecyclerView)?.adapter?.notifyItemChanged(pos)
        }
        if (group == null) return
        if (direction == ItemTouchHelper.RIGHT) {
            onSwipeCall(group)
        } else if (direction == ItemTouchHelper.LEFT) {
            onSwipeZalo(group)
        }
    }

    override fun onChildDraw(
        c: Canvas,
        recyclerView: RecyclerView,
        viewHolder: RecyclerView.ViewHolder,
        dX: Float,
        dY: Float,
        actionState: Int,
        isCurrentlyActive: Boolean
    ) {
        val itemView = viewHolder.itemView
        val w = itemView.width.toFloat().coerceAtLeast(1f)
        val clampedDx = dX.coerceIn(-w * 0.45f, w * 0.45f)

        if (abs(clampedDx) > w * 0.28f && isCurrentlyActive && !didTickHaptic) {
            didTickHaptic = true
            itemView.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        } else if (abs(clampedDx) < w * 0.12f) {
            didTickHaptic = false
        }

        if (abs(clampedDx) > 4f * d) {
            val r = 16f * d
            val top = itemView.top.toFloat()
            val bottom = itemView.bottom.toFloat()
            val cy = (top + bottom) * 0.5f
            val icSize = (20f * d).toInt()

            if (clampedDx > 0f) {
                // Swipe Right -> Emerald Call Reveal
                rect.set(itemView.left.toFloat(), top, itemView.left + clampedDx + r, bottom)
                bgPaint.shader = LinearGradient(
                    rect.left, top, rect.right, bottom,
                    palette.accentEmerald, palette.accentEmeraldDeep,
                    Shader.TileMode.CLAMP
                )
                c.drawRoundRect(rect, r, r, bgPaint)

                val icLeft = (itemView.left + 18f * d).toInt()
                callIcon?.setBounds(icLeft, (cy - icSize / 2f).toInt(), icLeft + icSize, (cy + icSize / 2f).toInt())
                callIcon?.draw(c)
                if (clampedDx > 84f * d) {
                    textPaint.textAlign = Paint.Align.LEFT
                    c.drawText("Gọi ngay", icLeft + icSize + 8f * d, cy + 4.5f * d, textPaint)
                }
            } else {
                // Swipe Left -> Cobalt Zalo Reveal
                rect.set(itemView.right + clampedDx - r, top, itemView.right.toFloat(), bottom)
                bgPaint.shader = LinearGradient(
                    rect.left, top, rect.right, bottom,
                    palette.accentCobalt, palette.accentCobaltDeep,
                    Shader.TileMode.CLAMP
                )
                c.drawRoundRect(rect, r, r, bgPaint)

                val icRight = (itemView.right - 18f * d).toInt()
                zaloIcon?.setBounds(icRight - icSize, (cy - icSize / 2f).toInt(), icRight, (cy + icSize / 2f).toInt())
                zaloIcon?.draw(c)
                if (abs(clampedDx) > 84f * d) {
                    textPaint.textAlign = Paint.Align.RIGHT
                    c.drawText("Mở Zalo", icRight - icSize - 8f * d, cy + 4.5f * d, textPaint)
                }
            }
        }

        super.onChildDraw(c, recyclerView, viewHolder, clampedDx, dY, actionState, isCurrentlyActive)
    }
}
