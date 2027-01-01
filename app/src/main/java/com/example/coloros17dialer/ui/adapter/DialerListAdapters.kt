package com.example.coloros17dialer.ui.adapter

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.provider.CallLog
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.RecyclerView
import com.example.coloros17dialer.R
import com.example.coloros17dialer.core.model.CallerTrustLevel
import com.example.coloros17dialer.core.model.ContactItem
import com.example.coloros17dialer.core.model.GroupedRecentCall
import com.example.coloros17dialer.core.util.ContactMerger
import com.example.coloros17dialer.core.util.CallTimeText
import com.example.coloros17dialer.ui.glass.LiquidStyle
import com.example.coloros17dialer.ui.glass.avatarGlass
import com.example.coloros17dialer.ui.glass.CircleBitmapDrawable
import com.example.coloros17dialer.core.util.ContactSection
import com.example.coloros17dialer.core.util.DayLabel
import com.example.coloros17dialer.ui.glass.UnifiedGlassTokens

class CallLogAdapter(
    private val context: Context,
    private var palette: UnifiedGlassTokens.Palette,
    private val onRowClick: (GroupedRecentCall, View) -> Unit,
    private val onCallClick: (String) -> Unit
) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

    private var items: List<GroupedRecentCall> = emptyList()
    private val d = context.resources.displayMetrics.density
    private fun dp(v: Float) = (v * d).toInt()

    private sealed class Row {
        data class Header(val label: String) : Row()
        data class Call(val group: GroupedRecentCall) : Row()
    }

    private var rows: List<Row> = emptyList()

    class HeaderHolder(val tv: TextView) : RecyclerView.ViewHolder(tv)

    private fun dayLabel(ts: Long): String = DayLabel.label(ts)

    private fun buildRows(list: List<GroupedRecentCall>): List<Row> {
        val out = ArrayList<Row>(list.size + 8)
        var lastLabel: String? = null
        for (g in list) {
            val label = dayLabel(g.primary.timestampMs)
            if (label != lastLabel) {
                out.add(Row.Header(label))
                lastLabel = label
            }
            out.add(Row.Call(g))
        }
        return out
    }

    fun submitList(newItems: List<GroupedRecentCall>, newPalette: UnifiedGlassTokens.Palette = palette) {
        val paletteChanged = newPalette != palette
        palette = newPalette
        val newRows = buildRows(newItems)
        if (paletteChanged) {
            items = newItems
            rows = newRows
            notifyDataSetChanged()
            return
        }
        val oldRows = rows
        val diff = DiffUtil.calculateDiff(object : DiffUtil.Callback() {
            override fun getOldListSize(): Int = oldRows.size
            override fun getNewListSize(): Int = newRows.size
            override fun areItemsTheSame(oldPos: Int, newPos: Int): Boolean {
                val a = oldRows[oldPos]
                val b = newRows[newPos]
                return when {
                    a is Row.Header && b is Row.Header -> a.label == b.label
                    a is Row.Call && b is Row.Call -> a.group.primary.id == b.group.primary.id
                    else -> false
                }
            }
            override fun areContentsTheSame(oldPos: Int, newPos: Int): Boolean =
                oldRows[oldPos] == newRows[newPos]
        }, false)
        items = newItems
        rows = newRows
        diff.dispatchUpdatesTo(this)
        notifyItemRangeChanged(0, itemCount, "khoi") // hàng kề bên đổi thì góc bo cũng đổi
    }

    class CallHolder(
        val root: LinearLayout,
        val badgeBox: FrameLayout,
        val badgeIcon: ImageView,
        val titleTv: TextView,
        val verifiedIcon: ImageView,
        val statusTv: TextView,
        val metaTv: TextView,
        val callBtn: FrameLayout,
        val initialTv: TextView,
        var boundAccent: Int = 0
    ) : RecyclerView.ViewHolder(root)

    override fun getItemViewType(position: Int): Int =
        if (rows[position] is Row.Header) VIEW_HEADER else VIEW_CALL

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        if (viewType == VIEW_HEADER) {
            val tv = TextView(context).apply {
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                letterSpacing = 0.03f
                setTextColor(palette.textSecondary)
                setPadding(dp(8f), dp(14f), dp(8f), dp(6f))
                layoutParams = RecyclerView.LayoutParams(
                    RecyclerView.LayoutParams.MATCH_PARENT,
                    RecyclerView.LayoutParams.WRAP_CONTENT
                )
            }
            return HeaderHolder(tv)
        }
        return createCallHolder()
    }

    private fun createCallHolder(): CallHolder {
        val card = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14f), dp(11f), dp(12f), dp(11f))
            minimumHeight = dp(70f)
            layoutParams = RecyclerView.LayoutParams(
                RecyclerView.LayoutParams.MATCH_PARENT,
                RecyclerView.LayoutParams.WRAP_CONTENT
            )
        }

        val badgeIcon = ImageView(context).apply { scaleType = ImageView.ScaleType.FIT_CENTER }
        val badgeBox = FrameLayout(context).apply {
            layoutParams = LinearLayout.LayoutParams(dp(46f), dp(46f)).apply { marginEnd = dp(13f) }
            addView(badgeIcon, FrameLayout.LayoutParams(dp(18f), dp(18f), Gravity.CENTER))
        }

        val initialTv = TextView(context).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(if (palette.isDark) Color.WHITE else palette.accentEmeraldDeep)
            gravity = Gravity.CENTER
            visibility = View.GONE
        }
        badgeBox.addView(
            initialTv,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT,
                Gravity.CENTER
            )
        )

        val textCol = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }

        val titleRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val titleTv = TextView(context).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16.5f)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            maxLines = 1
        }
        val verifiedIcon = ImageView(context).apply {
            setImageResource(R.drawable.ic_verified_seal)
            scaleType = ImageView.ScaleType.FIT_CENTER
            layoutParams = LinearLayout.LayoutParams(dp(14f), dp(14f)).apply { marginStart = dp(5f) }
        }
        titleRow.addView(titleTv)
        titleRow.addView(verifiedIcon)

        val statusTv = TextView(context).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            maxLines = 1
        }
        val metaTv = TextView(context).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
            setTextColor(palette.textMuted)
        }
        statusTv.maxWidth = dp(150f)
        statusTv.ellipsize = android.text.TextUtils.TruncateAt.END
        metaTv.maxLines = 1
        metaTv.ellipsize = android.text.TextUtils.TruncateAt.END
        textCol.addView(titleRow)
        textCol.addView(LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(2f), 0, 0)
            addView(statusTv, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { marginEnd = dp(8f) })
            addView(metaTv, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        })

        val callBtn = FrameLayout(context).apply {
            layoutParams = LinearLayout.LayoutParams(dp(46f), dp(46f))
            background = UnifiedGlassTokens.glassCard(palette, d, radiusDp = 23f)
            addView(
                ImageView(context).apply {
                    setImageResource(R.drawable.ic_phone_filled)
                    setColorFilter(if (palette.isDark) palette.accentEmerald else palette.accentEmeraldDeep)
                    scaleType = ImageView.ScaleType.FIT_CENTER
                },
                FrameLayout.LayoutParams(dp(19f), dp(19f), Gravity.CENTER)
            )
        }
        UnifiedGlassTokens.attachSpringPress(callBtn)

        card.addView(badgeBox)
        card.addView(textCol)
        card.addView(callBtn)

        return CallHolder(card, badgeBox, badgeIcon, titleTv, verifiedIcon, statusTv, metaTv, callBtn, initialTv)
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        when (val row = rows[position]) {
            is Row.Header -> {
                val tv = (holder as HeaderHolder).tv
                tv.text = row.label
                tv.setTextColor(palette.textSecondary)
            }
            is Row.Call -> { paintRow(holder.itemView, position); bindCall(holder as CallHolder, row.group) }
        }
    }

    /** Hàng đầu, giữa, cuối của một nhóm ghép thành một tấm kính liền. */
    private fun paintRow(v: android.view.View, pos: Int) {
        val first = pos == 0 || rows[pos - 1] is Row.Header
        val last = pos == rows.size - 1 || rows[pos + 1] is Row.Header
        v.background = UnifiedGlassTokens.groupRow(palette, d, first, last)
    }

    private fun bindCall(h: CallHolder, group: GroupedRecentCall) {
        h.root.translationX = 0f
        h.root.translationY = 0f
        val item = group.primary
        val accent = UnifiedGlassTokens.trustAccentColor(item.assessment.trustLevel, palette)

        val statusIconRes = when (item.assessment.trustLevel) {
            CallerTrustLevel.CONTACT -> R.drawable.ic_nav_contacts
            CallerTrustLevel.VERIFIED_UTILITY -> R.drawable.ic_status_verified
            CallerTrustLevel.SUSPICIOUS_ANNOY -> R.drawable.ic_status_warning
            CallerTrustLevel.SCAM_BLOCKED -> R.drawable.ic_status_blocked
            CallerTrustLevel.NEUTRAL_UNKNOWN -> R.drawable.ic_phone_outline
        }
        if (h.boundAccent != accent) {
            h.boundAccent = accent
            h.badgeBox.background = avatarGlass(palette, d, 23f, accent)
        }
        h.badgeIcon.setImageResource(statusIconRes)
        val ink = if (palette.isDark) LiquidStyle.mix(accent, Color.WHITE, 0.45f) else LiquidStyle.mix(accent, Color.BLACK, 0.42f)
        h.badgeIcon.setColorFilter(ink)
        h.initialTv.setTextColor(ink)
        val contactInitial: String? = if (item.assessment.trustLevel == CallerTrustLevel.CONTACT) {
            item.cachedName?.trim()?.firstOrNull { it.isLetterOrDigit() }?.uppercase()
        } else null
        if (contactInitial != null) {
            h.initialTv.text = contactInitial
            h.initialTv.visibility = View.VISIBLE
            h.badgeIcon.visibility = View.GONE
        } else {
            h.initialTv.visibility = View.GONE
            h.badgeIcon.visibility = View.VISIBLE
        }

        val baseTitle = item.cachedName ?: item.assessment.displayNumber
        h.titleTv.text = if (group.count > 1) "$baseTitle (${group.count})" else baseTitle
        h.titleTv.setTextColor(if (item.callType == CallLog.Calls.MISSED_TYPE) palette.accentCoral else palette.textPrimary)

        val showVerified = item.assessment.trustLevel == CallerTrustLevel.VERIFIED_UTILITY
        h.verifiedIcon.visibility = if (showVerified) View.VISIBLE else View.GONE
        h.verifiedIcon.setColorFilter(palette.accentEmerald)

        val statusLine = if (item.assessment.trustLevel == CallerTrustLevel.CONTACT) {
            item.assessment.carrierName.ifBlank { "Danh bạ" }
        } else {
            item.assessment.categoryLabel
        }
        val statusColor = if (item.callType == CallLog.Calls.MISSED_TYPE &&
            item.assessment.trustLevel == CallerTrustLevel.CONTACT
        ) palette.accentCoral else accent
        // Người trong danh bạ thì tên đã đủ; chỉ số lạ mới cần nhãn
        h.statusTv.visibility = if (item.assessment.trustLevel == CallerTrustLevel.CONTACT) View.GONE else View.VISIBLE
        h.statusTv.text = statusLine
        h.statusTv.setTextColor(statusColor)

        val relTime = CallTimeText.ago(item.timestampMs, System.currentTimeMillis())
        val (mark, word) = when (item.callType) {
            CallLog.Calls.OUTGOING_TYPE -> "Gọi đi" to "Cuộc gọi đi"
            CallLog.Calls.MISSED_TYPE -> "Nhỡ" to "Cuộc gọi nhỡ"
            CallLog.Calls.REJECTED_TYPE -> "Từ chối" to "Cuộc gọi đã từ chối"
            CallLog.Calls.BLOCKED_TYPE -> "Đã chặn" to "Cuộc gọi đã chặn"
            else -> "" to "Cuộc gọi đến"
        }
        h.metaTv.text = listOf(mark, if (mark.isEmpty()) relTime else relTime.replaceFirstChar { it.lowercase() }, item.simSlotLabel).filter { it.isNotBlank() }.joinToString(" · ")
        h.metaTv.contentDescription = "$word, $relTime, ${item.simSlotLabel}"

        h.root.setOnClickListener { onRowClick(group, h.root) }
        h.callBtn.contentDescription = "Gọi $baseTitle"
        h.callBtn.setOnClickListener { onCallClick(item.number) }
    }

    fun getItemAt(pos: Int): GroupedRecentCall? = (rows.getOrNull(pos) as? Row.Call)?.group

    override fun getItemCount(): Int = rows.size

    private companion object {
        const val VIEW_HEADER = 0
        const val VIEW_CALL = 1
    }
}

class ContactsAdapter(
    private val context: Context,
    private var palette: UnifiedGlassTokens.Palette,
    private val onTapCall: (ContactItem) -> Unit,
    private val onLongPressActions: (ContactItem, View) -> Unit,
    private val onOpenDetail: ((ContactItem) -> Unit)? = null
) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

    private var items: List<ContactItem> = emptyList()
    private val d = context.resources.displayMetrics.density
    private fun dp(v: Float) = (v * d).toInt()

    private sealed class Row {
        data class Section(val label: String) : Row()
        data class Person(val contact: ContactItem) : Row()
    }

    private var rows: List<Row> = emptyList()

    class SectionHolder(val tv: TextView) : RecyclerView.ViewHolder(tv)

    private val photoCache = android.util.LruCache<String, android.graphics.Bitmap>(150)
    private val photoExecutor = java.util.concurrent.Executors.newSingleThreadExecutor()
    private val mainHandler = android.os.Handler(android.os.Looper.getMainLooper())

    /** Gọi mỗi khi danh sách nhóm thay đổi (để vẽ thanh A–Z). */
    var onSectionsChanged: ((List<String>) -> Unit)? = null

    fun positionOfSection(label: String): Int =
        rows.indexOfFirst { it is Row.Section && it.label == label }

    private fun notifySections() {
        onSectionsChanged?.invoke(rows.filterIsInstance<Row.Section>().map { it.label })
    }

    private fun bindPhoto(h: ContactHolder, uri: String?) {
        h.avatarTv.tag = uri
        if (uri.isNullOrEmpty()) return
        val cached = photoCache.get(uri)
        if (cached != null) {
            h.avatarTv.text = ""
            h.avatarTv.background = CircleBitmapDrawable(cached)
            h.boundAccent = 0 // lần gắn sau phải vẽ lại nền mặc định
            return
        }
        photoExecutor.execute {
            val bmp = try {
                context.contentResolver.openInputStream(android.net.Uri.parse(uri))?.use {
                    android.graphics.BitmapFactory.decodeStream(it)
                }
            } catch (_: Throwable) {
                null
            }
            if (bmp != null) {
                photoCache.put(uri, bmp)
                mainHandler.post {
                    if (h.avatarTv.tag == uri) {
                        h.avatarTv.text = ""
                        h.avatarTv.background = CircleBitmapDrawable(bmp)
                        h.boundAccent = 0
                    }
                }
            }
        }
    }

    private fun sectionRank(c: ContactItem): Int = when (ContactSection.label(c)) {
        ContactSection.FAVORITES -> 0
        "#" -> 2
        else -> 1
    }

    private fun buildRows(source: List<ContactItem>): List<Row> {
        val list = ContactMerger.merge(source).sortedBy { sectionRank(it) }
        val out = ArrayList<Row>(list.size + 30)
        var last: String? = null
        for (c in list) {
            val label = ContactSection.label(c)
            if (label != last) {
                out.add(Row.Section(label))
                last = label
            }
            out.add(Row.Person(c))
        }
        return out
    }

    fun submitList(newItems: List<ContactItem>, newPalette: UnifiedGlassTokens.Palette = palette) {
        val paletteChanged = newPalette != palette
        palette = newPalette
        val newRows = buildRows(newItems)
        if (paletteChanged) {
            items = newItems
            rows = newRows
            notifyDataSetChanged()
            notifySections()
            return
        }
        val oldRows = rows
        val diff = DiffUtil.calculateDiff(object : DiffUtil.Callback() {
            override fun getOldListSize(): Int = oldRows.size
            override fun getNewListSize(): Int = newRows.size
            override fun areItemsTheSame(oldPos: Int, newPos: Int): Boolean {
                val a = oldRows[oldPos]
                val b = newRows[newPos]
                return when {
                    a is Row.Section && b is Row.Section -> a.label == b.label
                    a is Row.Person && b is Row.Person ->
                        a.contact.id == b.contact.id && a.contact.normalizedNumber == b.contact.normalizedNumber
                    else -> false
                }
            }
            override fun areContentsTheSame(oldPos: Int, newPos: Int): Boolean =
                oldRows[oldPos] == newRows[newPos]
        }, false)
        items = newItems
        rows = newRows
        diff.dispatchUpdatesTo(this)
        notifyItemRangeChanged(0, itemCount, "khoi") // hàng kề bên đổi thì góc bo cũng đổi
        notifySections()
    }

    class ContactHolder(
        val root: LinearLayout,
        val avatarTv: TextView,
        val starIcon: ImageView,
        val nameTv: TextView,
        val phoneTv: TextView,
        val callBtn: FrameLayout,
        var boundAccent: Int = 0
    ) : RecyclerView.ViewHolder(root)

    override fun getItemViewType(position: Int): Int =
        if (rows[position] is Row.Section) VIEW_SECTION else VIEW_PERSON

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        if (viewType == VIEW_SECTION) {
            val tv = TextView(context).apply {
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                letterSpacing = 0.03f
                setTextColor(palette.textSecondary)
                setPadding(dp(8f), dp(14f), dp(8f), dp(6f))
                layoutParams = RecyclerView.LayoutParams(
                    RecyclerView.LayoutParams.MATCH_PARENT,
                    RecyclerView.LayoutParams.WRAP_CONTENT
                )
            }
            return SectionHolder(tv)
        }
        return createContactHolder()
    }

    private fun createContactHolder(): ContactHolder {
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14f), dp(11f), dp(12f), dp(11f))
            minimumHeight = dp(70f)
            layoutParams = RecyclerView.LayoutParams(
                RecyclerView.LayoutParams.MATCH_PARENT,
                RecyclerView.LayoutParams.WRAP_CONTENT
            )
        }

        val avatarTv = TextView(context).apply {
            gravity = Gravity.CENTER
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            setTextColor(if (palette.isDark) Color.WHITE else palette.accentEmeraldDeep)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            layoutParams = LinearLayout.LayoutParams(dp(46f), dp(46f)).apply { marginEnd = dp(13f) }
        }

        val col = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val nameRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val starIcon = ImageView(context).apply {
            setImageResource(R.drawable.ic_star_filled)
            setColorFilter(palette.accentAmber)
            scaleType = ImageView.ScaleType.FIT_CENTER
            layoutParams = LinearLayout.LayoutParams(dp(13f), dp(13f)).apply { marginEnd = dp(5f) }
        }
        val nameTv = TextView(context).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setTextColor(palette.textPrimary)
            maxLines = 1
        }
        nameRow.addView(starIcon)
        nameRow.addView(nameTv)

        val phoneTv = TextView(context).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
            setTextColor(palette.textSecondary)
        }
        col.addView(nameRow)
        col.addView(phoneTv)

        val callBtn = FrameLayout(context).apply {
            layoutParams = LinearLayout.LayoutParams(dp(46f), dp(46f))
            background = UnifiedGlassTokens.glassCard(palette, d, radiusDp = 23f)
            addView(
                ImageView(context).apply {
                    setImageResource(R.drawable.ic_phone_filled)
                    setColorFilter(if (palette.isDark) palette.accentEmerald else palette.accentEmeraldDeep)
                    scaleType = ImageView.ScaleType.FIT_CENTER
                },
                FrameLayout.LayoutParams(dp(19f), dp(19f), Gravity.CENTER)
            )
        }

        UnifiedGlassTokens.attachSpringPress(callBtn)
        row.addView(avatarTv)
        row.addView(col)
        row.addView(callBtn)
        return ContactHolder(row, avatarTv, starIcon, nameTv, phoneTv, callBtn)
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        when (val row = rows[position]) {
            is Row.Section -> {
                val tv = (holder as SectionHolder).tv
                tv.text = row.label
                tv.setTextColor(if (palette.isDark) palette.accentEmerald else palette.accentEmeraldDeep)
            }
            is Row.Person -> { paintRow(holder.itemView, position); bindContact(holder as ContactHolder, row.contact) }
        }
    }

    /** Hàng đầu, giữa, cuối của một nhóm ghép thành một tấm kính liền. */
    private fun paintRow(v: android.view.View, pos: Int) {
        val first = pos == 0 || rows[pos - 1] is Row.Section
        val last = pos == rows.size - 1 || rows[pos + 1] is Row.Section
        v.background = UnifiedGlassTokens.groupRow(palette, d, first, last)
    }

    private fun bindContact(h: ContactHolder, c: ContactItem) {
        val avatarAccent = if (c.isStarred) palette.accentAmber else palette.accentEmerald
        h.avatarTv.text = c.name.firstOrNull()?.uppercase() ?: "?"
        if (h.boundAccent != avatarAccent) {
            h.boundAccent = avatarAccent
            h.avatarTv.background = avatarGlass(palette, d, 23f, avatarAccent)
            h.avatarTv.setTextColor(if (palette.isDark) LiquidStyle.mix(avatarAccent, Color.WHITE, 0.45f) else LiquidStyle.mix(avatarAccent, Color.BLACK, 0.42f))
        }
        // Mục Yêu thích đã có tiêu đề nhóm riêng nên không cần ngôi sao lặp ở từng dòng.
        h.starIcon.visibility = View.GONE
        h.nameTv.text = c.name
        bindPhoto(h, c.photoUri)
        val numbers = listOf(c.phoneNumber) + c.extraNumbers.map { it.phoneNumber }
        h.phoneTv.text = if (numbers.size <= 2) {
            numbers.joinToString(" · ")
        } else {
            numbers.take(2).joinToString(" · ") + " · +${numbers.size - 2}"
        }

        h.root.setOnClickListener {
            val open = onOpenDetail
            if (open != null) open(c) else onLongPressActions(c, h.root)
        }
        h.root.setOnLongClickListener {
            onLongPressActions(c, h.root)
            true
        }
        h.callBtn.contentDescription = "Gọi ${c.name}"
        h.callBtn.setOnClickListener {
            if (c.extraNumbers.isEmpty()) onTapCall(c) else onLongPressActions(c, h.root)
        }
    }

    override fun getItemCount(): Int = rows.size

    private companion object {
        const val VIEW_SECTION = 0
        const val VIEW_PERSON = 1
    }
}
