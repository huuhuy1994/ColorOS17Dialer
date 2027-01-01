package com.example.coloros17dialer.ui.glass

import android.app.Dialog
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.text.InputType
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.Window
import android.view.WindowManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/**
 * Custom Liquid Glass Bottom Sheet system.
 * Matches the exact Smoked Slate / Porcelain Light Glass 26dp floating capsule design.
 */
object LiquidGlassBottomSheet {

    data class ActionRow(
        val iconRes: Int,
        val title: String,
        val accentColor: Int? = null,
        val onClick: () -> Unit
    )

    fun showActions(
        context: Context,
        palette: UnifiedGlassTokens.Palette,
        title: String,
        subtitle: String? = null,
        actions: List<ActionRow>
    ) {
        val d = context.resources.displayMetrics.density
        fun dp(v: Float) = (v * d).toInt()

        val dialog = createDialog(context)
        val sheet = createSheetContainer(context, palette, d)

        sheet.addView(TextView(context).apply {
            setPadding(dp(8f), 0, dp(8f), 0)
            text = title
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 22f)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(palette.textPrimary)
        })
        if (!subtitle.isNullOrBlank()) {
            sheet.addView(TextView(context).apply {
                text = subtitle
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f)
                setTextColor(palette.textSecondary)
                setPadding(dp(8f), dp(3f), dp(8f), dp(14f))
            })
        } else {
            sheet.addView(View(context).apply {
                layoutParams = LinearLayout.LayoutParams(1, dp(12f))
            })
        }

        val listHost = GlassRows(context, palette)
        actions.forEach { act ->
            listHost.add(act.iconRes, act.title, act.accentColor) {
                dialog.dismiss()
                act.onClick()
            }
        }

        val maxListPx = (context.resources.displayMetrics.heightPixels * 0.56f).toInt()
        val scrollBox = object : ScrollView(context) {
            override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
                val cappedH = MeasureSpec.makeMeasureSpec(maxListPx, MeasureSpec.AT_MOST)
                super.onMeasure(widthMeasureSpec, cappedH)
            }
        }.apply {
            isVerticalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
            addView(listHost)
        }
        sheet.addView(
            scrollBox,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        )

        val cancelBtn = TextView(context).apply {
            text = "Đóng"
            gravity = Gravity.CENTER
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(palette.textPrimary)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(54f)
            ).apply { topMargin = dp(12f) }
            background = UnifiedGlassTokens.glassCard(palette, d, radiusDp = 27f)
            setOnClickListener { dialog.dismiss() }
        }
        UnifiedGlassTokens.attachSpringPress(cancelBtn)
        sheet.addView(cancelBtn)

        showSheetDialog(context, dialog, sheet, d)
    }

    /** Thanh chỉnh âm lượng cuộc gọi, có nút − / + lớn khi phím cứng không phản hồi. */
    fun showCallVolume(
        context: Context,
        palette: UnifiedGlassTokens.Palette,
        audioManager: android.media.AudioManager
    ) {
        val d = context.resources.displayMetrics.density
        fun dp(v: Float) = (v * d).toInt()
        val stream = android.media.AudioManager.STREAM_VOICE_CALL
        val minVol = audioManager.getStreamMinVolume(stream)
        val maxVol = audioManager.getStreamMaxVolume(stream)

        val dialog = createDialog(context)
        val sheet = createSheetContainer(context, palette, d)

        val header = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        header.addView(TextView(context).apply {
            text = "Âm lượng cuộc gọi"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 22f)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(palette.textPrimary)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        })
        val valueTv = TextView(context).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(palette.accentEmerald)
        }
        header.addView(valueTv)
        sheet.addView(header)

        val trackBg = android.graphics.drawable.GradientDrawable().apply {
            cornerRadius = dp(8f).toFloat()
            setColor(Color.argb(70, 255, 255, 255))
            setSize(0, dp(16f))
        }
        val trackFg = android.graphics.drawable.ClipDrawable(
            android.graphics.drawable.GradientDrawable().apply {
                cornerRadius = dp(8f).toFloat()
                setColor(palette.accentEmerald)
                setSize(0, dp(16f))
            },
            Gravity.START,
            android.graphics.drawable.ClipDrawable.HORIZONTAL
        )
        val track = android.graphics.drawable.LayerDrawable(arrayOf<android.graphics.drawable.Drawable>(trackBg, trackFg)).apply {
            setId(0, android.R.id.background)
            setId(1, android.R.id.progress)
        }
        val seek = android.widget.SeekBar(context).apply {
            max = maxVol - minVol
            progress = (audioManager.getStreamVolume(stream) - minVol).coerceIn(0, maxVol - minVol)
            progressDrawable = track
            thumbTintList = android.content.res.ColorStateList.valueOf(Color.WHITE)
            splitTrack = false
            contentDescription = "Âm lượng cuộc gọi"
            setPadding(dp(14f), dp(18f), dp(14f), dp(18f))
            layoutParams = LinearLayout.LayoutParams(0, dp(56f), 1f)
        }
        fun refreshValue() {
            valueTv.text = "${seek.progress + minVol} / $maxVol"
        }
        refreshValue()
        seek.setOnSeekBarChangeListener(object : android.widget.SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: android.widget.SeekBar?, progress: Int, fromUser: Boolean) {
                if (fromUser) {
                    try {
                        audioManager.setStreamVolume(stream, progress + minVol, 0)
                    } catch (_: Throwable) {
                    }
                }
                refreshValue()
            }

            override fun onStartTrackingTouch(sb: android.widget.SeekBar?) {}
            override fun onStopTrackingTouch(sb: android.widget.SeekBar?) {}
        })

        fun stepButton(label: String, direction: Int): TextView = TextView(context).apply {
            text = label
            gravity = Gravity.CENTER
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 24f)
            setTextColor(palette.textPrimary)
            contentDescription = if (direction > 0) "Tăng âm lượng" else "Giảm âm lượng"
            layoutParams = LinearLayout.LayoutParams(dp(52f), dp(52f))
            background = UnifiedGlassTokens.glassCard(palette, d, radiusDp = 26f)
            setOnClickListener {
                try {
                    audioManager.adjustStreamVolume(
                        stream,
                        if (direction > 0) android.media.AudioManager.ADJUST_RAISE else android.media.AudioManager.ADJUST_LOWER,
                        0
                    )
                } catch (_: Throwable) {
                }
                seek.progress = (audioManager.getStreamVolume(stream) - minVol).coerceIn(0, maxVol - minVol)
                refreshValue()
            }
        }

        val sliderRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val minusBtn = stepButton("−", -1)
        val plusBtn = stepButton("+", 1)
        UnifiedGlassTokens.attachSpringPress(minusBtn)
        UnifiedGlassTokens.attachSpringPress(plusBtn)
        sliderRow.addView(minusBtn)
        sliderRow.addView(seek)
        sliderRow.addView(plusBtn)
        sheet.addView(
            sliderRow,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(10f) }
        )

        val closeBtn = TextView(context).apply {
            text = "Xong"
            gravity = Gravity.CENTER
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(palette.textPrimary)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(54f)
            ).apply { topMargin = dp(12f) }
            background = UnifiedGlassTokens.glassCard(palette, d, radiusDp = 27f)
            setOnClickListener { dialog.dismiss() }
        }
        UnifiedGlassTokens.attachSpringPress(closeBtn)
        sheet.addView(closeBtn)

        showSheetDialog(context, dialog, sheet, d)
    }

    /** Tấm kính chứa nội dung tùy ý (dùng cho hướng dẫn thiết lập lần đầu). */
    fun showContent(
        context: Context,
        palette: UnifiedGlassTokens.Palette,
        title: String,
        subtitle: String,
        content: android.view.View,
        closeLabel: String,
        onDismiss: () -> Unit
    ): Dialog {
        val d = context.resources.displayMetrics.density
        fun dp(v: Float) = (v * d).toInt()
        val dialog = createDialog(context)
        val sheet = createSheetContainer(context, palette, d)
        sheet.addView(TextView(context).apply {
            setPadding(dp(8f), 0, dp(8f), 0)
            text = title
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 22f)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(palette.textPrimary)
        })
        sheet.addView(TextView(context).apply {
            text = subtitle
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f)
            setTextColor(palette.textSecondary)
            setPadding(dp(8f), dp(6f), dp(8f), dp(10f))
        })
        val scroll = android.widget.ScrollView(context).apply {
            isVerticalScrollBarEnabled = false
            addView(content)
        }
        sheet.addView(
            scroll,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
        )
        val closeBtn = TextView(context).apply {
            text = closeLabel
            gravity = Gravity.CENTER
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(palette.textPrimary)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(54f)
            ).apply { topMargin = dp(12f) }
            background = UnifiedGlassTokens.glassCard(palette, d, radiusDp = 27f)
            setOnClickListener { dialog.dismiss() }
        }
        UnifiedGlassTokens.attachSpringPress(closeBtn)
        sheet.addView(closeBtn)
        dialog.setOnDismissListener { onDismiss() }
        showSheetDialog(context, dialog, sheet, d)
        return dialog
    }

    fun showTextInput(
        context: Context,
        palette: UnifiedGlassTokens.Palette,
        title: String,
        subtitle: String,
        hint: String,
        initialText: String = "",
        numericOnly: Boolean = false,
        confirmLabel: String = "Lưu",
        onConfirm: (String) -> Unit
    ) {
        val d = context.resources.displayMetrics.density
        fun dp(v: Float) = (v * d).toInt()

        val dialog = createDialog(context)
        val sheet = createSheetContainer(context, palette, d)

        sheet.addView(TextView(context).apply {
            setPadding(dp(8f), 0, dp(8f), 0)
            text = title
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 22f)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(palette.textPrimary)
        })
        sheet.addView(TextView(context).apply {
            text = subtitle
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f)
            setTextColor(palette.textSecondary)
            setPadding(dp(8f), dp(3f), dp(8f), dp(14f))
        })

        val input = EditText(context).apply {
            this.hint = hint
            setText(initialText)
            setSelection(initialText.length)
            setHintTextColor(palette.textMuted)
            setTextColor(palette.textPrimary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16.5f)
            inputType = if (numericOnly) InputType.TYPE_CLASS_PHONE else InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            setPadding(dp(20f), dp(15f), dp(20f), dp(15f))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(14f) }
            background = UnifiedGlassTokens.glassCard(palette, d, radiusDp = 27f)
        }
        sheet.addView(input)

        sheet.addView(
            GlassActionBar(context, palette, 60f)
                .side(com.example.coloros17dialer.R.drawable.ic_g_close, "Đóng") { dialog.dismiss() }
                .green(com.example.coloros17dialer.R.drawable.ic_g_check, confirmLabel) {
                    dialog.dismiss()
                    onConfirm(input.text.toString())
                },
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        )

        @Suppress("DEPRECATION")
        dialog.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        showSheetDialog(context, dialog, sheet, d)
    }

    /** Bảng có tiêu đề, một phần nội dung và thanh nút. [wire] gắn việc cho thanh nút khi đã có dialog. */
    fun showPanel(
        context: Context, palette: UnifiedGlassTokens.Palette, title: String, subtitle: String?, content: View, bar: GlassActionBar, wire: (Dialog) -> Unit
    ): Dialog {
        val d = context.resources.displayMetrics.density
        fun dp(v: Float) = (v * d).toInt()
        val dialog = createDialog(context)
        val sheet = createSheetContainer(context, palette, d)
        sheet.addView(TextView(context).apply {
            setPadding(dp(8f), 0, dp(8f), 0)
            text = title
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 22f)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(palette.textPrimary)
        })
        if (!subtitle.isNullOrBlank()) sheet.addView(TextView(context).apply {
            text = subtitle
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f)
            setTextColor(palette.textSecondary)
            setPadding(dp(8f), dp(3f), dp(8f), 0)
        })
        sheet.addView(content, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(14f); bottomMargin = dp(12f) })
        sheet.addView(bar, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        wire(dialog)
        showSheetDialog(context, dialog, sheet, d)
        return dialog
    }

    private fun createDialog(context: Context): Dialog =
        Dialog(context).apply {
            requestWindowFeature(Window.FEATURE_NO_TITLE)
            window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            window?.setDimAmount(0.44f)
            setCancelable(true)
            setCanceledOnTouchOutside(true)
        }

    private fun createSheetContainer(
        context: Context,
        palette: UnifiedGlassTokens.Palette,
        d: Float
    ): LinearLayout {
        fun dp(v: Float) = (v * d).toInt()
        val sheet = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14f), dp(22f), dp(14f), dp(14f))
            background = UnifiedGlassTokens.sheetSurface(palette, d, radiusDp = 38f)
            clipChildren = false
        }
        return sheet
    }

    private fun showSheetDialog(context: Context, dialog: Dialog, sheet: LinearLayout, d: Float) {
        fun dp(v: Float) = (v * d).toInt()
        val root = FrameLayout(context).apply {
            setPadding(dp(12f), dp(24f), dp(12f), dp(20f))
            setOnClickListener { dialog.dismiss() }
            addView(
                sheet,
                FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.WRAP_CONTENT,
                    Gravity.BOTTOM
                )
            )
        }
        sheet.setOnClickListener { /* keep open */ }
        dialog.setContentView(root)
        dialog.window?.setLayout(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT
        )
        dialog.show()
        LiquidBehind.blur(dialog)
        UnifiedGlassTokens.springRevealView(sheet, slideFromY = 56f * d, startScale = 0.96f)
    }
}
