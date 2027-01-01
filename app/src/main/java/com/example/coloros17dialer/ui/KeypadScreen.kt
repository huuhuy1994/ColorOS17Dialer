package com.example.coloros17dialer.ui

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.provider.CallLog
import android.text.SpannableString
import android.text.Spanned
import android.text.TextUtils
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.example.coloros17dialer.R
import com.example.coloros17dialer.core.storage.DialerPrefs
import com.example.coloros17dialer.core.data.TelecomRepository
import com.example.coloros17dialer.core.model.CallerAssessment
import com.example.coloros17dialer.core.model.CallerTrustLevel
import com.example.coloros17dialer.core.model.ContactItem
import com.example.coloros17dialer.core.model.RecentCallItem
import com.example.coloros17dialer.core.t9.KeypadMatcher
import com.example.coloros17dialer.core.t9.T9Name
import com.example.coloros17dialer.core.t9.VietnameseT9Matcher
import com.example.coloros17dialer.core.util.CallTimeText
import com.example.coloros17dialer.core.util.DialCodes
import com.example.coloros17dialer.core.spam.VietnamesePhoneClassifier
import com.example.coloros17dialer.ui.glass.GlassKeypadView
import com.example.coloros17dialer.ui.glass.LiquidEnv
import com.example.coloros17dialer.ui.glass.LiquidScene
import com.example.coloros17dialer.ui.glass.RoundGlassAction
import com.example.coloros17dialer.ui.glass.UnifiedGlassTokens
import com.example.coloros17dialer.ui.glass.instantPress
import com.example.coloros17dialer.ui.glass.setCappedTextSize

/**
 * Màn hình quay số: số đang gõ ở trên, người khớp ở giữa, tấm phím liền khối và thanh Gọi ở dưới.
 * Thanh Gọi nằm đúng chỗ của dock nên khi mở bàn phím, dock như biến thành thanh Gọi.
 */
@SuppressLint("ViewConstructor")
class KeypadScreen(
    context: Context,
    private val palette: UnifiedGlassTokens.Palette,
    private val prefs: DialerPrefs,
    private val repo: TelecomRepository,
    private val host: Host
) : FrameLayout(context) {

    /** Những việc màn hình quay số nhờ màn hình chính làm hộ. */
    interface Host {
        val digits: StringBuilder
        val contacts: List<ContactItem>
        val recents: List<RecentCallItem>
        val simCount: Int
        fun keyFeedback(key: Char)
        fun haptic()
        /** Số trong khay nhớ: null nếu không có, chuỗi rỗng nếu có nhưng chưa đọc. */
        fun clipboardHint(): String?
        fun readClipboard(): String?
        fun toast(text: String)
        fun runSpecialCode(code: String): Boolean
        fun callVoicemail()
        fun assignSpeedDial(digit: Int)
        fun copyNumber(number: String)
        fun saveContact(number: String)
        fun sendSms(number: String)
        fun editNote(number: String)
        fun blockNumber(number: String)
        fun unblockNumber(number: String)
        fun bindPhoto(target: TextView, uri: String?)
        fun inBackground(block: () -> Unit)
        fun close()
        /** Kéo xuống để đóng: 1 là mở hết, 0 là đóng. */
        fun dragTo(progress: Float)
        fun dragEnd(close: Boolean)
    }

    private class Match(
        val title: CharSequence,
        val initial: String,
        val subtitle: CharSequence,
        val number: String,
        val photoUri: String? = null,
        val iconRes: Int = 0
    )

    private val d = resources.displayMetrics.density
    private val digits get() = host.digits
    private val accent = if (palette.isDark) palette.accentEmerald else palette.accentEmeraldDeep
    private val names = HashMap<String, T9Name>()

    private val backdrop = View(context)
    private val dangerBackdrop = View(context)
    private val calmScene = UnifiedGlassTokens.screenBackdrop(palette)
    private val alarmScene = UnifiedGlassTokens.screenBackdrop(palette, palette.accentCoral)
    private val column = LinearLayout(context)
    private val topArea = LinearLayout(context)
    private val numberTv = TextView(context)
    private val infoTv = TextView(context)
    private val pasteChip: LinearLayout
    private val pasteTv = TextView(context)
    private val listCard = LinearLayout(context)
    private val rows: List<Row>
    private val warnCard = LinearLayout(context)
    private val warnIcon = ImageView(context)
    private val warnTitle = TextView(context)
    private val warnText = TextView(context)
    private val warnActions = LinearLayout(context)
    private val quickActions = LinearLayout(context)
    private val pad: GlassKeypadView
    private val bar = LinearLayout(context)
    private val callPill = FrameLayout(context)
    private val holdFill = View(context)
    private val callLabel = TextView(context)
    private val callHint = TextView(context)

    private var maxRows = 3
    private var capsuleShown = false
    private var insetTop = 0
    private var insetBottom = 0
    private var assessedFor = ""
    private var assessment: CallerAssessment? = null
    private var danger = false
    private var holdAnim: ValueAnimator? = null
    private val assess = Runnable {
        val raw = digits.toString()
        host.inBackground {
            val result = try { repo.evaluateNumber(raw) } catch (_: Throwable) { null }
            post {
                if (digits.toString() == raw) {
                    assessedFor = raw
                    assessment = result
                    refresh()
                }
            }
        }
    }

    init {
        isClickable = true
        clipChildren = false
        backdrop.background = calmScene
        dangerBackdrop.background = alarmScene
        dangerBackdrop.alpha = 0f
        addView(backdrop, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        addView(dangerBackdrop, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))

        column.orientation = LinearLayout.VERTICAL
        column.clipChildren = false
        column.clipToPadding = false
        addView(column, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))

        topArea.orientation = LinearLayout.VERTICAL
        topArea.gravity = Gravity.CENTER_HORIZONTAL
        topArea.clipChildren = false
        column.addView(topArea, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))

        numberTv.typeface = Typeface.create("sans-serif-light", Typeface.NORMAL)
        numberTv.gravity = Gravity.CENTER
        numberTv.maxLines = 1
        numberTv.isSingleLine = true
        numberTv.ellipsize = TextUtils.TruncateAt.START
        numberTv.fontFeatureSettings = "tnum"
        numberTv.includeFontPadding = false
        numberTv.setOnLongClickListener {
            if (digits.isNotEmpty()) {
                host.haptic()
                host.copyNumber(digits.toString())
            }
            true
        }
        topArea.addView(numberTv, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(52f)))

        infoTv.setCappedTextSize(14.5f)
        infoTv.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        infoTv.gravity = Gravity.CENTER
        infoTv.maxLines = 1
        infoTv.ellipsize = TextUtils.TruncateAt.END
        topArea.addView(infoTv, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(22f)).apply { topMargin = dp(4f) })

        pasteChip = chip(R.drawable.ic_copy_number, pasteTv, accent) { pasteNumber() }
        topArea.addView(pasteChip, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, dp(44f)).apply { topMargin = dp(4f) })

        listCard.orientation = LinearLayout.VERTICAL
        listCard.background = UnifiedGlassTokens.glassCard(palette, d, radiusDp = 28f)
        rows = List(3) { Row(it == 0).also { r -> listCard.addView(r, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(ROW_DP))) } }
        topArea.addView(listCard, fullWidth(14f))

        buildWarning()
        topArea.addView(View(context), LinearLayout.LayoutParams(1, 0, 1f))
        buildQuickActions()

        topArea.addOnLayoutChangeListener { _, _, t, _, b, _, ot, _, ob ->
            if (b - t != ob - ot) post { fitRows() }
        }

        pad = GlassKeypadView(
            context, palette,
            mapOf('1' to "Thư thoại", '2' to "ABC", '3' to "DEF", '4' to "GHI", '5' to "JKL", '6' to "MNO",
                '7' to "PQRS", '8' to "TUV", '9' to "WXYZ", '*' to ",", '0' to "+", '#' to ";"),
            GlassKeypadView.keyHeightPx(context),
            onHold = ::onKeyHeld,
            onKey = ::onKey
        )
        column.addView(pad, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(10f) })
        buildBar()
        refreshSpeedDial()
        applyPadding()
        refresh()
    }

    // ---- dựng giao diện ---------------------------------------------------------------------

    private fun dp(v: Float): Int = (v * d).toInt()

    private fun fullWidth(top: Float) =
        LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(top) }

    private fun icon(res: Int, sizeDp: Float, tint: Int) = ImageView(context).apply {
        setImageResource(res)
        setColorFilter(tint)
        scaleType = ImageView.ScaleType.FIT_CENTER
        layoutParams = LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp))
    }

    private fun chip(iconRes: Int, label: TextView, tint: Int, onClick: () -> Unit) = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER
        setPadding(dp(15f), 0, dp(18f), 0)
        background = UnifiedGlassTokens.glassCard(palette, d, radiusDp = 22f)
        addView(icon(iconRes, 18f, tint).apply { (layoutParams as LinearLayout.LayoutParams).marginEnd = dp(8f) })
        label.setCappedTextSize(14.5f)
        label.typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
        label.setTextColor(palette.textPrimary)
        addView(label)
        setOnClickListener {
            host.haptic()
            onClick()
        }
        UnifiedGlassTokens.attachSpringPress(this)
    }

    private fun buildWarning() {
        warnCard.orientation = LinearLayout.HORIZONTAL
        warnCard.setPadding(dp(16f), dp(14f), dp(16f), dp(14f))
        warnIcon.scaleType = ImageView.ScaleType.FIT_CENTER
        warnCard.addView(warnIcon, LinearLayout.LayoutParams(dp(25f), dp(25f)).apply { marginEnd = dp(13f) })
        val texts = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        warnTitle.setCappedTextSize(16.5f)
        warnTitle.typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
        warnTitle.setTextColor(palette.textPrimary)
        warnText.setCappedTextSize(14f)
        warnText.setTextColor(palette.textPrimary)
        warnText.alpha = 0.86f
        warnText.maxLines = 3
        texts.addView(warnTitle)
        texts.addView(warnText, fullWidth(3f))
        warnCard.addView(texts, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        warnCard.visibility = View.GONE
        topArea.addView(warnCard, fullWidth(12f))

        warnActions.gravity = Gravity.CENTER
        warnActions.visibility = View.GONE
        topArea.addView(warnActions, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(44f)).apply { topMargin = dp(12f) })
    }

    private fun buildQuickActions() {
        fun add(iconRes: Int, label: String, tint: Int, act: (String) -> Unit) {
            val item = RoundGlassAction(context, palette, iconRes, label, tint) {
                host.haptic()
                val number = DialCodes.withoutPostDial(digits.toString())
                if (number.isNotEmpty()) act(number)
            }
            quickActions.addView(item, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        }
        quickActions.clipChildren = false
        add(R.drawable.ic_person_add, "Lưu danh bạ", accent) { host.saveContact(it) }
        add(R.drawable.ic_sms_quick, "Nhắn tin", accent) { host.sendSms(it) }
        add(R.drawable.ic_call_note, "Ghi chú", accent) { host.editNote(it) }
        add(R.drawable.ic_list_block, "Chặn số", palette.textPrimary) { host.blockNumber(it) }
        quickActions.visibility = View.GONE
        topArea.addView(quickActions, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            bottomMargin = dp(20f)
        })
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun buildBar() {
        bar.orientation = LinearLayout.HORIZONTAL
        bar.gravity = Gravity.CENTER_VERTICAL
        bar.clipChildren = false
        val capsule = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(4f), dp(6f), dp(6f), dp(6f))
            background = UnifiedGlassTokens.glassCard(palette, d, radiusDp = 34f, isCapsuleDock = true)
        }
        val collapse = FrameLayout(context).apply {
            contentDescription = "Thu bàn phím"
            addView(icon(R.drawable.ic_chevron_down, 24f, palette.textPrimary), LayoutParams(dp(24f), dp(24f), Gravity.CENTER))
            setOnClickListener {
                host.haptic()
                host.close()
            }
        }
        UnifiedGlassTokens.attachSpringPress(collapse)
        capsule.addView(collapse, LinearLayout.LayoutParams(dp(56f), dp(56f)))

        holdFill.background = GradientDrawable().apply { setColor(Color.argb(74, 255, 255, 255)) }
        holdFill.pivotX = 0f
        holdFill.scaleX = 0f
        callPill.clipToOutline = true
        callPill.addView(holdFill, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        callLabel.setCappedTextSize(17f)
        callLabel.typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
        callLabel.setTextColor(Color.WHITE)
        callLabel.maxLines = 1
        callLabel.includeFontPadding = false
        callHint.setCappedTextSize(12f)
        callHint.setTextColor(Color.WHITE)
        callHint.maxLines = 1
        callHint.includeFontPadding = false
        val labels = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            addView(callLabel)
            addView(callHint, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(3f) })
        }
        val inner = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            addView(icon(R.drawable.ic_phone_filled, 22f, Color.WHITE).apply { (layoutParams as LinearLayout.LayoutParams).marginEnd = dp(11f) })
            addView(labels)
        }
        callPill.addView(inner, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        callPill.setOnClickListener { if (!danger) placeCall(null) else host.toast("Giữ nút để vẫn gọi số này") }
        callPill.setOnLongClickListener {
            when {
                danger -> placeCall(null)
                host.simCount < 2 -> return@setOnLongClickListener false
                else -> placeCall(if (smartSlot() == 0) 1 else 0)
            }
            true
        }
        callPill.setOnTouchListener { v, e -> onCallTouch(v, e) }
        capsule.addView(callPill, LinearLayout.LayoutParams(0, dp(56f), 1f))
        bar.addView(capsule, LinearLayout.LayoutParams(0, dp(68f), 1f).apply { marginEnd = dp(10f) })

        val erase = FrameLayout(context).apply {
            contentDescription = "Xóa một số"
            background = UnifiedGlassTokens.glassCard(palette, d, radiusDp = 34f, isCapsuleDock = true)
            addView(icon(R.drawable.ic_backspace, 24f, palette.textPrimary), LayoutParams(dp(24f), dp(24f), Gravity.CENTER))
        }
        erase.instantPress(onHold = {
            if (digits.isNotEmpty()) {
                host.haptic()
                digits.clear()
                refresh()
            }
        }) {
            if (digits.isNotEmpty()) {
                host.haptic()
                digits.deleteCharAt(digits.length - 1)
                refresh()
            }
        }
        bar.addView(erase, LinearLayout.LayoutParams(dp(68f), dp(68f)))
        column.addView(bar, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(68f)))
    }

    /** Một người khớp: chạm vào hàng để điền số, chạm nút tròn để gọi luôn. */
    private inner class Row(first: Boolean) : FrameLayout(context) {
        private val photo = TextView(context)
        private val mark = ImageView(context)
        private val title = TextView(context)
        private val sub = TextView(context)
        private val call = FrameLayout(context)
        private var shown: Match? = null
        private var plainAvatar = false

        init {
            if (!first) addView(View(context).apply {
                setBackgroundColor(if (palette.isDark) Color.argb(38, 214, 232, 244) else Color.argb(43, 71, 97, 130))
            }, LayoutParams(LayoutParams.MATCH_PARENT, dp(0.9f).coerceAtLeast(1), Gravity.TOP).apply { marginStart = dp(66f); marginEnd = dp(16f) })
            val line = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(14f), 0, dp(9f), 0)
            }
            val avatar = FrameLayout(context)
            photo.gravity = Gravity.CENTER
            photo.setCappedTextSize(16f)
            photo.typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            photo.setTextColor(palette.textPrimary)
            avatar.addView(photo, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
            mark.scaleType = ImageView.ScaleType.FIT_CENTER
            avatar.addView(mark, LayoutParams(dp(20f), dp(20f), Gravity.CENTER))
            line.addView(avatar, LinearLayout.LayoutParams(dp(40f), dp(40f)).apply { marginEnd = dp(12f) })
            val texts = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
            title.setCappedTextSize(16f)
            title.typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            title.setTextColor(palette.textPrimary)
            sub.setCappedTextSize(13.5f)
            sub.setTextColor(palette.textSecondary)
            sub.fontFeatureSettings = "tnum"
            for (tv in arrayOf(title, sub)) {
                tv.maxLines = 1
                tv.ellipsize = TextUtils.TruncateAt.END
                tv.includeFontPadding = false
            }
            texts.addView(title)
            texts.addView(sub, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(4f) })
            line.addView(texts, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            call.background = UnifiedGlassTokens.glassCard(palette, d, radiusDp = 22f)
            call.addView(icon(R.drawable.ic_phone_filled, 19f, accent), LayoutParams(dp(19f), dp(19f), Gravity.CENTER))
            call.setOnClickListener {
                val m = shown ?: return@setOnClickListener
                host.haptic()
                if (repo.placeCall(m.number)) {
                    digits.clear()
                    refresh()
                }
            }
            UnifiedGlassTokens.attachSpringPress(call)
            line.addView(call, LinearLayout.LayoutParams(dp(44f), dp(44f)).apply { marginStart = dp(8f) })
            addView(line, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
            setOnClickListener {
                val m = shown ?: return@setOnClickListener
                host.haptic()
                digits.clear().append(m.number)
                refresh()
            }
        }

        fun bind(m: Match) {
            shown = m
            title.text = m.title
            sub.text = m.subtitle
            call.contentDescription = "Gọi ${m.title}"
            photo.tag = null
            if (!plainAvatar || m.photoUri != null) {
                photo.background = UnifiedGlassTokens.glassCard(palette, d, radiusDp = 20f, tintColor = palette.accentEmerald, tintStrength = 0.42f)
                plainAvatar = true
            }
            if (m.iconRes != 0) {
                photo.text = ""
                mark.visibility = View.VISIBLE
                mark.setImageResource(m.iconRes)
                mark.setColorFilter(palette.textPrimary)
            } else {
                mark.visibility = View.GONE
                photo.text = m.initial
            }
            if (m.photoUri != null) {
                plainAvatar = false
                host.bindPhoto(photo, m.photoUri)
            }
        }
    }

    // ---- lề và chỗ trống --------------------------------------------------------------------

    fun setInsets(top: Int, bottom: Int) {
        insetTop = top
        insetBottom = bottom
        applyPadding()
    }

    /** Viên "Đang gọi" đang hiện ở trên cùng thì số phải lùi xuống dưới nó. */
    fun setCapsuleShown(shown: Boolean) {
        if (capsuleShown == shown) return
        capsuleShown = shown
        applyPadding()
    }

    private fun applyPadding() {
        column.setPadding(dp(12f), insetTop + dp(if (capsuleShown) 42f else 12f), dp(12f), insetBottom + dp(8f))
    }

    private fun fitRows() {
        val used = dp(52f + 4f + 22f + 14f + 10f)
        val fit = ((topArea.height - used) / dp(ROW_DP)).coerceIn(1, 3)
        if (fit != maxRows) {
            maxRows = fit
            refresh()
        }
    }

    /** 0 là đóng, 1 là mở hết. Tấm phím trồi lên còn thanh Gọi hiện ra ngay chỗ của dock. */
    fun setProgress(p: Float) {
        visibility = if (p <= 0.004f) View.GONE else View.VISIBLE
        if (danger) LiquidScene.swap(this, if (p > 0.5f) alarmScene else calmScene)
        backdrop.alpha = p
        dangerBackdrop.visibility = if (danger) View.VISIBLE else View.GONE
        dangerBackdrop.alpha = if (danger) p else 0f
        val late = ((p - 0.2f) / 0.8f).coerceIn(0f, 1f)
        topArea.alpha = late
        topArea.translationY = -(1f - p) * dp(22f)
        pad.alpha = (p * 1.3f).coerceAtMost(1f)
        pad.translationY = (1f - p) * (pad.height.takeIf { it > 0 } ?: dp(300f)) * 0.6f
        bar.alpha = p
        val s = 0.94f + 0.06f * p
        bar.scaleX = s
        bar.scaleY = s
    }

    // ---- kéo xuống để đóng ------------------------------------------------------------------

    private var dragStartY = 0f
    private var dragging = false
    private var tracker: VelocityTracker? = null
    private val slop = ViewConfiguration.get(context).scaledTouchSlop

    override fun onInterceptTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                dragStartY = e.rawY
                dragging = false
            }
            MotionEvent.ACTION_MOVE -> {
                // Chỉ bắt đầu kéo từ vùng phía trên; trên tấm phím mọi cái chạm đều là bấm phím.
                val fromTop = dragStartY < padTopOnScreen()
                if (fromTop && e.pointerCount == 1 && e.rawY - dragStartY > slop * 1.5f) {
                    beginDrag(e)
                    return true
                }
            }
        }
        return false
    }

    private fun padTopOnScreen(): Int {
        val at = IntArray(2)
        pad.getLocationOnScreen(at)
        return at[1]
    }

    private fun beginDrag(e: MotionEvent) {
        dragging = true
        dragStartY = e.rawY
        tracker?.recycle()
        tracker = VelocityTracker.obtain()
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        val moved = (e.rawY - dragStartY).coerceAtLeast(0f)
        when (e.actionMasked) {
            MotionEvent.ACTION_MOVE -> {
                if (!dragging && dragStartY < padTopOnScreen() && moved > slop * 1.5f) beginDrag(e)
                if (dragging) {
                    tracker?.addMovement(e)
                    host.dragTo(1f - (moved / (pad.height.coerceAtLeast(1) * 1.25f)).coerceIn(0f, 1f))
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> if (dragging) {
                dragging = false
                tracker?.computeCurrentVelocity(1000)
                val speed = tracker?.yVelocity ?: 0f
                tracker?.recycle()
                tracker = null
                host.dragEnd(e.actionMasked == MotionEvent.ACTION_UP && (moved > pad.height * 0.35f || (moved > dp(24f) && speed > dp(650f))))
            }
        }
        return true
    }

    // ---- bấm phím ---------------------------------------------------------------------------

    private fun onKey(key: Char) {
        if (digits.length < MAX_LENGTH) {
            digits.append(key)
            if ((key == '#' || key == '*') && host.runSpecialCode(digits.toString())) digits.clear()
            refresh()
        }
        host.keyFeedback(key)
    }

    private fun onKeyHeld(key: Char, typed: Boolean) {
        host.haptic()
        // Phím đã ăn ngay lúc chạm nên khi giữ phải rút lại số vừa gõ.
        if (typed && digits.isNotEmpty() && digits.last() == key) digits.deleteCharAt(digits.length - 1)
        when (key) {
            '0' -> digits.append('+')
            // Nghỉ và chờ chỉ có nghĩa khi đứng sau một số.
            '*' -> if (digits.isNotEmpty()) digits.append(',')
            '#' -> if (digits.isNotEmpty()) digits.append(';')
            '1' -> host.callVoicemail()
            else -> {
                val n = key - '0'
                val entry = prefs.getSpeedDial(n)
                if (entry != null) {
                    host.toast("Quay số nhanh phím $n: ${entry.name}")
                    repo.placeCall(entry.normalizedNumber)
                } else {
                    host.assignSpeedDial(n)
                }
            }
        }
        refresh()
    }

    private fun pasteNumber() {
        val number = host.readClipboard().orEmpty()
        if (number.isEmpty()) {
            host.toast("Khay nhớ không có số điện thoại")
        } else {
            digits.clear().append(number)
            refresh()
        }
    }

    fun refreshSpeedDial() {
        val letters = mapOf(2 to "ABC", 3 to "DEF", 4 to "GHI", 5 to "JKL", 6 to "MNO", 7 to "PQRS", 8 to "TUV", 9 to "WXYZ")
        for (n in 2..9) {
            val entry = prefs.getSpeedDial(n)
            pad.setSub('0' + n, entry?.name ?: letters.getValue(n), entry != null)
        }
    }

    private fun smartSlot(): Int = repo.resolveSmartSimSlot(DialCodes.withoutPostDial(digits.toString())).coerceIn(0, 1)

    private fun placeCall(slot: Int?) {
        host.haptic()
        if (digits.isEmpty()) {
            val last = host.recents.firstOrNull()?.number
            if (!last.isNullOrEmpty()) {
                digits.append(last)
                refresh()
            }
        } else if (repo.placeCall(digits.toString(), slot)) {
            // Đã gọi thì dọn ô nhập như app gốc; bấm Gọi khi ô trống sẽ hiện lại số vừa gọi.
            digits.clear()
            refresh()
        }
    }

    /** Số đã chặn phải giữ nút đủ 1 giây mới gọi, để không lỡ tay gọi lại số lừa đảo. */
    private fun onCallTouch(v: View, e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                UnifiedGlassTokens.springTo(v, androidx.dynamicanimation.animation.DynamicAnimation.SCALE_X, 0.965f, 900f, 0.7f)
                UnifiedGlassTokens.springTo(v, androidx.dynamicanimation.animation.DynamicAnimation.SCALE_Y, 0.965f, 900f, 0.7f)
                if (danger) {
                    host.haptic()
                    holdAnim?.cancel()
                    var stopped = false
                    holdAnim = ValueAnimator.ofFloat(0f, 1f).apply {
                        duration = HOLD_TO_CALL_MS
                        interpolator = null
                        addUpdateListener { holdFill.scaleX = it.animatedValue as Float }
                        addListener(object : android.animation.AnimatorListenerAdapter() {
                            override fun onAnimationCancel(animation: android.animation.Animator) { stopped = true }
                            override fun onAnimationEnd(animation: android.animation.Animator) {
                                holdFill.scaleX = 0f
                                if (!stopped) placeCall(null)
                            }
                        })
                        start()
                    }
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                UnifiedGlassTokens.springTo(v, androidx.dynamicanimation.animation.DynamicAnimation.SCALE_X, 1f, 900f, 0.7f)
                UnifiedGlassTokens.springTo(v, androidx.dynamicanimation.animation.DynamicAnimation.SCALE_Y, 1f, 900f, 0.7f)
                holdAnim?.cancel()
                holdAnim = null
            }
        }
        return danger
    }

    // ---- cập nhật theo số đang gõ -----------------------------------------------------------

    fun refresh() {
        val raw = digits.toString()
        val isCode = raw.any { it == '*' || it == '#' }
        showNumber(raw)
        pad.contentDescription = null

        removeCallbacks(assess)
        if (raw != assessedFor) assessment = null
        if (raw.length >= 8 && !isCode && assessment == null) postDelayed(assess, 90L)
        val verdict = assessment?.takeIf { raw == assessedFor }

        val found = when {
            raw.isEmpty() -> latestCallers()
            isCode -> codeMatches(raw)
            else -> findMatches(raw)
        }
        val risky = verdict != null && (verdict.trustLevel == CallerTrustLevel.SCAM_BLOCKED || verdict.trustLevel == CallerTrustLevel.SUSPICIOUS_ANNOY)
        showWarning(if (risky) verdict else null)

        val known = found.any { it.photoUri != null || it.iconRes == 0 }
        val offerActions = !risky && !isCode && raw.length >= 6 && contactHits == 0
        quickActions.visibility = if (offerActions) View.VISIBLE else View.GONE
        val room = if (offerActions) (maxRows - 2).coerceAtLeast(1) else maxRows
        val list = if (risky) emptyList() else found.take(room)
        listCard.visibility = if (list.isEmpty()) View.GONE else View.VISIBLE
        rows.forEachIndexed { i, r ->
            val m = list.getOrNull(i)
            r.visibility = if (m == null) View.GONE else View.VISIBLE
            if (m != null) r.bind(m)
        }
        showInfo(raw, isCode, verdict, found.size, known)
        updateCallLabels()
    }

    private fun showNumber(raw: String) {
        val shown = if (raw.isEmpty()) "Nhập số" else KeypadMatcher.formatTyping(raw)
        numberTv.text = shown
        numberTv.setTextColor(if (raw.isEmpty()) palette.textSecondary else palette.textPrimary)
        numberTv.setTextSize(
            TypedValue.COMPLEX_UNIT_DIP,
            when {
                raw.isEmpty() -> 36f
                shown.length <= 12 -> 42f
                shown.length <= 16 -> 34f
                shown.length <= 20 -> 28f
                else -> 22f
            }
        )
    }

    private var contactHits = 0

    private fun latestCallers(): List<Match> {
        contactHits = 0
        val seen = HashSet<String>()
        return host.recents.asSequence()
            .filter { it.number.isNotBlank() && seen.add(it.assessment.normalizedNumber) }
            .take(3).map { recentMatch(it, "") }.toList()
    }

    private fun recentMatch(r: RecentCallItem, q: String): Match {
        val shownNumber = r.assessment.displayNumber
        val title = r.cachedName?.takeIf { it.isNotBlank() } ?: shownNumber
        val kind = when (r.callType) {
            CallLog.Calls.MISSED_TYPE -> "Gọi nhỡ"
            CallLog.Calls.OUTGOING_TYPE -> "Gọi đi"
            CallLog.Calls.BLOCKED_TYPE -> "Đã chặn"
            CallLog.Calls.REJECTED_TYPE -> "Từ chối"
            else -> "Gọi đến"
        }
        val ago = CallTimeText.ago(r.timestampMs, System.currentTimeMillis()).replaceFirstChar { it.lowercase() }
        val named = title != shownNumber
        return Match(
            title = if (named) title else mark(title, KeypadMatcher.numberRange(title, q)),
            initial = title.trim().firstOrNull()?.uppercase() ?: "?",
            subtitle = if (q.isNotEmpty() && named) mark(shownNumber, KeypadMatcher.numberRange(shownNumber, q)) else "$kind · $ago",
            number = r.number,
            iconRes = if (named) 0 else R.drawable.ic_nav_recents
        )
    }

    private fun findMatches(raw: String): List<Match> {
        val q = raw.filter { it.isDigit() }
        val hits = KeypadMatcher.search(host.contacts, raw) { names.getOrPut(it) { T9Name(it) } }
        contactHits = hits.size
        val out = ArrayList<Match>(hits.size)
        for (h in hits) {
            if (out.size >= 3) { out.add(out.last()); continue }
            val byNumber = h.number.normalizedNumber.contains(q)
            val shown = VietnamesePhoneClassifier.formatDisplayNumber(h.number.normalizedNumber)
            out += Match(
                title = if (byNumber) h.contact.name else mark(h.contact.name, names.getOrPut(h.contact.name) { T9Name(h.contact.name) }.range(q)),
                initial = h.contact.name.trim().firstOrNull()?.uppercase() ?: "?",
                subtitle = if (byNumber) mark(shown, KeypadMatcher.numberRange(shown, q)) else shown,
                number = h.number.normalizedNumber,
                photoUri = h.contact.photoUri
            )
        }
        if (q.length >= 2) {
            val taken = hits.flatMapTo(HashSet()) { h -> listOf(h.contact.normalizedNumber) + h.contact.extraNumbers.map { it.normalizedNumber } }
            for (r in host.recents) {
                val norm = r.assessment.normalizedNumber
                if (norm.contains(q) && taken.add(norm)) out += recentMatch(r, q)
            }
        }
        if (out.isEmpty() && q.length >= 2) noteMatch(raw)?.let { out += it }
        return out
    }

    /** Mã như *101# chỉ khớp khi đã lưu đúng mã đó trong danh bạ. */
    private fun codeMatches(raw: String): List<Match> {
        val c = host.contacts.firstOrNull { it.normalizedNumber == raw }
        contactHits = if (c == null) 0 else 1
        return if (c == null) emptyList() else listOf(Match(c.name, c.name.take(1).uppercase(), raw, raw, c.photoUri))
    }

    private fun noteMatch(raw: String): Match? {
        fun hit(all: Map<String, String>) = all.entries.firstOrNull { (num, text) ->
            VietnameseT9Matcher.matches(raw, num, VietnameseT9Matcher.nameToT9Digits(text))
        }
        val note = hit(prefs.getAllCallNotes())
        val tag = if (note == null) hit(prefs.getAllUserTagLabels()) else null
        val e = note ?: tag ?: return null
        return Match(e.value.take(40), "", "${if (note != null) "Ghi chú" else "Nhãn"} · ${VietnamesePhoneClassifier.formatDisplayNumber(e.key)}", e.key, iconRes = R.drawable.ic_call_note)
    }

    private fun mark(text: String, range: IntRange?): CharSequence {
        if (range == null || range.last >= text.length) return text
        return SpannableString(text).apply {
            setSpan(ForegroundColorSpan(accent), range.first, range.last + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            setSpan(StyleSpan(Typeface.BOLD), range.first, range.last + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
    }

    private fun showInfo(raw: String, isCode: Boolean, verdict: CallerAssessment?, count: Int, known: Boolean) {
        val clip = if (raw.isEmpty()) host.clipboardHint() else null
        pasteChip.visibility = if (clip != null) View.VISIBLE else View.GONE
        infoTv.visibility = if (clip != null || danger || warnCard.visibility == View.VISIBLE) View.GONE else View.VISIBLE
        if (clip != null) {
            pasteTv.text = if (clip.isEmpty()) "Dán số vừa sao chép" else "Dán ${VietnamesePhoneClassifier.formatDisplayNumber(clip)}"
            return
        }
        infoTv.setTextColor(palette.textSecondary)
        val carrier = if (raw.length in 3..11 || raw.startsWith("+")) {
            VietnamesePhoneClassifier.detectVietnameseCarrier(VietnamesePhoneClassifier.normalizeNumber(raw))
        } else ""
        infoTv.text = when {
            raw.isEmpty() -> "Gõ số hoặc tên bằng phím chữ"
            isCode && DialCodes.isCompleteCarrierCode(raw) -> "Mã nhà mạng · bấm Gọi để thực hiện"
            isCode -> "Đang nhập mã · kết thúc bằng phím #"
            raw.length >= MAX_LENGTH -> "Đã đủ $MAX_LENGTH ký tự"
            verdict?.trustLevel == CallerTrustLevel.VERIFIED_UTILITY -> {
                infoTv.setTextColor(accent)
                verdict.categoryLabel
            }
            count > 0 && known -> listOf(carrier.takeIf { raw.startsWith("0") && raw.length >= 3 }.orEmpty(), "$count người khớp").filter { it.isNotEmpty() }.joinToString(" · ")
            raw.length >= 6 -> listOf(carrier, "Chưa có trong danh bạ").filter { it.isNotEmpty() }.joinToString(" · ")
            else -> carrier.takeIf { raw.length >= 3 && it != "Không xác định" }.orEmpty().ifEmpty { "Chưa khớp với ai" }
        }
    }

    private fun showWarning(a: CallerAssessment?) {
        val blocked = a?.trustLevel == CallerTrustLevel.SCAM_BLOCKED
        if (danger != blocked) {
            danger = blocked
            holdAnim?.cancel()
            LiquidScene.swap(this, if (blocked) alarmScene else calmScene)
            dangerBackdrop.visibility = View.VISIBLE
            dangerBackdrop.animate().alpha(if (blocked) 1f else 0f)
                .setDuration(if (LiquidEnv.still(context)) 0L else 260L)
                .withEndAction { if (!danger) dangerBackdrop.visibility = View.GONE }.start()
        }
        if (callPill.tag != blocked) {
            callPill.tag = blocked
            callPill.background = if (blocked) {
                UnifiedGlassTokens.luminousActionButton(Color.parseColor("#CF3A3A"), Color.parseColor("#A82525"), d, radiusDp = 28f)
            } else {
                UnifiedGlassTokens.luminousActionButton(Color.parseColor("#0B8F65"), Color.parseColor("#056B4B"), d, radiusDp = 28f)
            }
        }
        val shown = a != null
        warnCard.visibility = if (shown) View.VISIBLE else View.GONE
        warnActions.visibility = warnCard.visibility
        if (a == null) return
        val tint = if (blocked) palette.accentCoral else palette.accentAmber
        warnCard.background = UnifiedGlassTokens.glassCard(palette, d, radiusDp = 28f, tintColor = tint, tintStrength = if (palette.isDark) 0.4f else 0.22f)
        warnIcon.setImageResource(if (blocked) R.drawable.ic_list_block else R.drawable.ic_status_warning)
        warnIcon.setColorFilter(if (palette.isDark) UnifiedGlassTokens.blendColor(tint, Color.WHITE, 0.45f) else tint)
        warnTitle.text = a.categoryLabel
        warnText.text = if (a.reportCount > 0 && !a.detailSubtitle.contains("báo cáo")) "${a.detailSubtitle} · ${a.reportCount} báo cáo" else a.detailSubtitle
        warnActions.removeAllViews()
        fun add(iconRes: Int, label: String, act: (String) -> Unit) {
            val tv = TextView(context).apply { text = label }
            warnActions.addView(
                chip(iconRes, tv, palette.textPrimary) { act(DialCodes.withoutPostDial(digits.toString())) },
                LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, dp(44f)).apply { marginStart = dp(5f); marginEnd = dp(5f) }
            )
        }
        if (blocked) add(R.drawable.ic_check_circle, "Bỏ chặn") { host.unblockNumber(it) }
        else add(R.drawable.ic_list_block, "Chặn số") { host.blockNumber(it) }
        add(R.drawable.ic_call_note, "Ghi chú") { host.editNote(it) }
    }

    /** Chặn, bỏ chặn hoặc sửa danh bạ xong thì phải xét lại số đang gõ. */
    fun reassess() {
        assessedFor = ""
        assessment = null
        refresh()
    }

    private fun updateCallLabels() {
        when {
            danger -> {
                callLabel.text = "Vẫn gọi"
                callHint.text = "Giữ 1 giây để gọi"
            }
            digits.isEmpty() -> {
                callLabel.text = "Gọi"
                callHint.text = if (host.recents.isEmpty()) "" else "Gọi lại số gần nhất"
            }
            host.simCount >= 2 -> {
                // Số đã nhớ SIM riêng thì nút Gọi hiện đúng SIM sẽ dùng cho số đó.
                val slot = smartSlot()
                callLabel.text = "Gọi · SIM ${slot + 1}"
                callHint.text = "Giữ để gọi SIM ${2 - slot}"
            }
            else -> {
                callLabel.text = "Gọi"
                callHint.text = ""
            }
        }
        callHint.visibility = if (callHint.text.isEmpty()) View.GONE else View.VISIBLE
        callPill.contentDescription = if (callHint.text.isEmpty()) callLabel.text else "${callLabel.text}. ${callHint.text}"
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        removeCallbacks(assess)
        holdAnim?.cancel()
    }

    companion object {
        const val MAX_LENGTH = 48
        private const val ROW_DP = 62f
        private const val HOLD_TO_CALL_MS = 1_000L
    }
}
