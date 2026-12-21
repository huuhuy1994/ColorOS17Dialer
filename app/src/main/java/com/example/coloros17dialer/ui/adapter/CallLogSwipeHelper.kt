package com.example.coloros17dialer.ui.adapter

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.view.HapticFeedbackConstants
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.RecyclerView
import com.example.coloros17dialer.R
import com.example.coloros17dialer.core.model.GroupedRecentCall
import com.example.coloros17dialer.core.model.SwipeActionOption
import com.example.coloros17dialer.ui.glass.UnifiedGlassTokens
import kotlin.math.abs

/**
 * 120Hz Non-Destructive Spring-Back Configurable Swipe Actions for Call Log rows (v5.1.0).
 * Dynamically adapts direction lock, gradient color, vector icon, and pill label to whichever
 * of the 9 SwipeActionOptions the user assigns to Swipe Right and Swipe Left.
 */
class CallLogSwipeHelper(
    context: Context,
    private val palette: UnifiedGlassTokens.Palette,
    private val isEnabledProvider: () -> Boolean,
    private val rightActionProvider: () -> SwipeActionOption,
    private val leftActionProvider: () -> SwipeActionOption,
    private val itemAt: (Int) -> GroupedRecentCall?,
    private val onSwipeTriggered: (GroupedRecentCall, SwipeActionOption) -> Unit
) : ItemTouchHelper.SimpleCallback(0, ItemTouchHelper.LEFT or ItemTouchHelper.RIGHT) {

    private val d = context.resources.displayMetrics.density

    private val iconCache: Map<SwipeActionOption, Drawable?> = mapOf(
        SwipeActionOption.CALL to loadTinted(context, R.drawable.ic_phone_filled),
        SwipeActionOption.SMS to loadTinted(context, R.drawable.ic_sms_quick),
        SwipeActionOption.ZALO to loadTinted(context, R.drawable.ic_zalo_chat),
        SwipeActionOption.MULTI_CHAT to loadTinted(context, R.drawable.ic_chat_multi),
        SwipeActionOption.DELETE_OPTIONS to loadTinted(context, R.drawable.ic_trash_delete),
        SwipeActionOption.BLOCK_NOW to loadTinted(context, R.drawable.ic_status_blocked),
        SwipeActionOption.CALLBACK_REMINDER to loadTinted(context, R.drawable.ic_alarm_callback),
        SwipeActionOption.NOTE_OR_TAG to loadTinted(context, R.drawable.ic_call_note),
        SwipeActionOption.COPY_NUMBER to loadTinted(context, R.drawable.ic_copy_number),
        SwipeActionOption.NONE to null
    )

    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = (1.1f * d).coerceAtLeast(1.2f)
        color = Color.argb(120, 255, 255, 255)
    }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = 13f * d
        typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
    }
    private val rect = RectF()

    private var didTickHaptic = false
    private var activeDragHolder: RecyclerView.ViewHolder? = null
    private var lastActiveDx = 0f

    private fun loadTinted(ctx: Context, resId: Int): Drawable? =
        ContextCompat.getDrawable(ctx, resId)?.mutate()?.apply { setTint(Color.WHITE) }

    private fun colorsFor(action: SwipeActionOption): Pair<Int, Int> = when (action) {
        SwipeActionOption.CALL -> palette.accentEmerald to palette.accentEmeraldDeep
        SwipeActionOption.SMS -> palette.accentCobalt to palette.accentCobaltDeep
        SwipeActionOption.ZALO -> Color.parseColor("#0084FF") to Color.parseColor("#005CC8")
        SwipeActionOption.MULTI_CHAT -> Color.parseColor("#0EA5E9") to Color.parseColor("#1D4ED8")
        SwipeActionOption.DELETE_OPTIONS -> palette.accentCoral to palette.accentCoralDeep
        SwipeActionOption.BLOCK_NOW -> Color.parseColor("#DC2626") to Color.parseColor("#991B1B")
        SwipeActionOption.CALLBACK_REMINDER -> Color.parseColor("#F59E0B") to Color.parseColor("#B45309")
        SwipeActionOption.NOTE_OR_TAG -> Color.parseColor("#8B5CF6") to Color.parseColor("#5B21B6")
        SwipeActionOption.COPY_NUMBER -> Color.parseColor("#14B8A6") to Color.parseColor("#0F766E")
        SwipeActionOption.NONE -> Color.TRANSPARENT to Color.TRANSPARENT
    }

    override fun isItemViewSwipeEnabled(): Boolean = isEnabledProvider()

    override fun getSwipeDirs(recyclerView: RecyclerView, viewHolder: RecyclerView.ViewHolder): Int {
        if (!isEnabledProvider()) return 0
        if (viewHolder !is CallLogAdapter.CallHolder) return 0
        var dirs = 0
        if (rightActionProvider() != SwipeActionOption.NONE) dirs = dirs or ItemTouchHelper.RIGHT
        if (leftActionProvider() != SwipeActionOption.NONE) dirs = dirs or ItemTouchHelper.LEFT
        return dirs
    }

    // Never commit a destructive ItemTouchHelper swipe — ALWAYS recover cleanly back to x = 0!
    override fun getSwipeThreshold(viewHolder: RecyclerView.ViewHolder): Float = 2.5f

    override fun getSwipeEscapeVelocity(defaultValue: Float): Float = Float.MAX_VALUE

    override fun getSwipeVelocityThreshold(defaultValue: Float): Float = 0f

    override fun onMove(
        recyclerView: RecyclerView,
        viewHolder: RecyclerView.ViewHolder,
        target: RecyclerView.ViewHolder
    ): Boolean = false

    override fun onSwiped(viewHolder: RecyclerView.ViewHolder, direction: Int) {
        viewHolder.itemView.translationX = 0f
    }

    override fun clearView(recyclerView: RecyclerView, viewHolder: RecyclerView.ViewHolder) {
        super.clearView(recyclerView, viewHolder)
        viewHolder.itemView.translationX = 0f
        if (activeDragHolder === viewHolder) {
            activeDragHolder = null
            lastActiveDx = 0f
            didTickHaptic = false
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
        val maxPull = w * 0.42f
        val triggerThreshold = (w * 0.24f).coerceAtLeast(82f * d)

        val rightAct = rightActionProvider()
        val leftAct = leftActionProvider()

        // Clamp disabled direction strictly to 0
        val allowedDx = when {
            dX > 0f && rightAct == SwipeActionOption.NONE -> 0f
            dX < 0f && leftAct == SwipeActionOption.NONE -> 0f
            else -> dX
        }

        val visualDx = when {
            allowedDx > maxPull -> maxPull + (allowedDx - maxPull) * 0.22f
            allowedDx < -maxPull -> -maxPull + (allowedDx + maxPull) * 0.22f
            else -> allowedDx
        }.coerceIn(-w * 0.50f, w * 0.50f)

        if (isCurrentlyActive) {
            activeDragHolder = viewHolder
            lastActiveDx = visualDx
            if (abs(visualDx) >= triggerThreshold && !didTickHaptic) {
                didTickHaptic = true
                itemView.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
            } else if (abs(visualDx) < triggerThreshold * 0.65f) {
                didTickHaptic = false
            }
        } else if (activeDragHolder === viewHolder) {
            val committedDx = lastActiveDx
            activeDragHolder = null
            lastActiveDx = 0f
            didTickHaptic = false

            if (abs(committedDx) >= triggerThreshold) {
                val chosenAction = if (committedDx > 0f) rightAct else leftAct
                if (chosenAction != SwipeActionOption.NONE) {
                    val pos = viewHolder.bindingAdapterPosition
                    val group = if (pos != RecyclerView.NO_POSITION) itemAt(pos) else null
                    if (group != null) {
                        itemView.post { onSwipeTriggered(group, chosenAction) }
                    }
                }
            }
        }

        val gap = 8f * d
        val revealW = abs(visualDx) - gap
        val activeAction = if (visualDx > 0f) rightAct else leftAct
        if (revealW > 8f * d && activeAction != SwipeActionOption.NONE) {
            val r = 16f * d
            val top = itemView.top.toFloat()
            val bottom = itemView.bottom.toFloat()
            val cy = (top + bottom) * 0.5f
            val icSize = (20f * d).toInt()
            val alphaFrac = ((revealW - 8f * d) / (40f * d)).coerceIn(0f, 1f)
            val (topCol, botCol) = colorsFor(activeAction)
            val icon = iconCache[activeAction]
            val label = activeAction.swipeLabel

            if (visualDx > 0f) {
                val pLeft = itemView.left.toFloat()
                val pRight = (itemView.left + visualDx - gap).coerceAtLeast(pLeft + 1f)
                rect.set(pLeft, top, pRight, bottom)
                bgPaint.shader = LinearGradient(rect.left, top, rect.right, bottom, topCol, botCol, Shader.TileMode.CLAMP)
                bgPaint.alpha = (alphaFrac * 245f).toInt().coerceIn(0, 255)
                c.drawRoundRect(rect, r, r, bgPaint)
                c.drawRoundRect(rect, r, r, rimPaint)

                if (revealW > 36f * d) {
                    val icLeft = (pLeft + 16f * d).toInt()
                    icon?.alpha = (alphaFrac * 255f).toInt()
                    icon?.setBounds(icLeft, (cy - icSize / 2f).toInt(), icLeft + icSize, (cy + icSize / 2f).toInt())
                    icon?.draw(c)
                    if (revealW > 96f * d && label.isNotEmpty()) {
                        textPaint.alpha = (alphaFrac * 255f).toInt()
                        textPaint.textAlign = Paint.Align.LEFT
                        c.drawText(label, icLeft + icSize + 8f * d, cy + 4.5f * d, textPaint)
                    }
                }
            } else {
                val pRight = itemView.right.toFloat()
                val pLeft = (itemView.right + visualDx + gap).coerceAtMost(pRight - 1f)
                rect.set(pLeft, top, pRight, bottom)
                bgPaint.shader = LinearGradient(rect.left, top, rect.right, bottom, topCol, botCol, Shader.TileMode.CLAMP)
                bgPaint.alpha = (alphaFrac * 245f).toInt().coerceIn(0, 255)
                c.drawRoundRect(rect, r, r, bgPaint)
                c.drawRoundRect(rect, r, r, rimPaint)

                if (revealW > 36f * d) {
                    val icRight = (pRight - 16f * d).toInt()
                    icon?.alpha = (alphaFrac * 255f).toInt()
                    icon?.setBounds(icRight - icSize, (cy - icSize / 2f).toInt(), icRight, (cy + icSize / 2f).toInt())
                    icon?.draw(c)
                    if (revealW > 96f * d && label.isNotEmpty()) {
                        textPaint.alpha = (alphaFrac * 255f).toInt()
                        textPaint.textAlign = Paint.Align.RIGHT
                        c.drawText(label, icRight - icSize - 8f * d, cy + 4.5f * d, textPaint)
                    }
                }
            }
        }

        itemView.translationX = visualDx
    }
}
