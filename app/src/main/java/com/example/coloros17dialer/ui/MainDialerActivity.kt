package com.example.coloros17dialer.ui

import android.Manifest
import android.app.role.RoleManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.Settings
import android.telecom.TelecomManager
import android.text.Editable
import android.text.TextWatcher
import android.text.format.DateUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.View
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import com.example.coloros17dialer.core.data.TelecomRepository
import com.example.coloros17dialer.core.model.CallerTrustLevel
import com.example.coloros17dialer.core.model.ContactItem
import com.example.coloros17dialer.core.model.GlassThemeMode
import com.example.coloros17dialer.core.model.RecentCallItem
import com.example.coloros17dialer.core.model.ShieldProfile
import com.example.coloros17dialer.core.spam.VietnamesePhoneClassifier
import com.example.coloros17dialer.core.storage.DialerPrefs
import com.example.coloros17dialer.core.t9.VietnameseT9Matcher
import com.example.coloros17dialer.core.update.InAppUpdateManager
import com.example.coloros17dialer.ui.glass.UnifiedGlassTokens

class MainDialerActivity : AppCompatActivity() {

    private lateinit var prefs: DialerPrefs
    private lateinit var repo: TelecomRepository
    private lateinit var palette: UnifiedGlassTokens.Palette

    private lateinit var rootContainer: FrameLayout
    private lateinit var dynamicCapsuleText: TextView
    private lateinit var dynamicCapsuleView: LinearLayout
    private lateinit var pageHost: FrameLayout
    private lateinit var bottomDock: LinearLayout

    private var currentTab = 0 // 0=Bàn phím, 1=Gần đây, 2=Danh bạ, 3=Khiên
    private var dialedDigits = StringBuilder()
    private var cachedContacts: List<ContactItem> = emptyList()
    private var recentFilterIndex = 0 // 0=Tất cả, 1=Nhỡ, 2=Đã chặn

    private val navTabViews = mutableListOf<LinearLayout>()
    private val navTabLabels = mutableListOf<TextView>()

    private val roleLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        renderCurrentTab()
    }

    private val permLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        cachedContacts = repo.loadContacts()
        renderCurrentTab()
    }

    private val exportBackupLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            try {
                contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(prefs.exportBackupJson().toByteArray(Charsets.UTF_8))
                }
                Toast.makeText(this, "Đã xuất sao lưu JSON thành công!", Toast.LENGTH_SHORT).show()
            } catch (t: Throwable) {
                Toast.makeText(this, "Lỗi xuất file: ${t.message}", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private val importBackupLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            try {
                val txt = contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() } ?: ""
                if (prefs.importBackupJson(txt)) {
                    Toast.makeText(this, "Đã khôi phục cấu hình & danh sách chặn!", Toast.LENGTH_SHORT).show()
                    rebuildShell()
                } else {
                    Toast.makeText(this, "File sao lưu không hợp lệ.", Toast.LENGTH_SHORT).show()
                }
            } catch (t: Throwable) {
                Toast.makeText(this, "Lỗi đọc file: ${t.message}", Toast.LENGTH_SHORT).show()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        prefs = DialerPrefs(this)
        repo = TelecomRepository(this)

        requestInitialPermissionsAndRoles()
        handleIncomingDialIntent(intent)
        rebuildShell()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIncomingDialIntent(intent)
        if (currentTab == 0) renderCurrentTab()
    }

    override fun onResume() {
        super.onResume()
        cachedContacts = repo.loadContacts()
        updateDynamicCapsuleStatus()
        renderCurrentTab()
    }

    private fun handleIncomingDialIntent(i: Intent?) {
        val data = i?.data ?: return
        if (data.scheme == "tel") {
            val num = data.schemeSpecificPart?.filter { it.isDigit() || it == '+' || it == '*' || it == '#' } ?: ""
            if (num.isNotEmpty()) {
                dialedDigits.clear().append(num)
                currentTab = 0
            }
        }
    }

    private fun requestInitialPermissionsAndRoles() {
        val needed = mutableListOf(
            Manifest.permission.READ_PHONE_STATE,
            Manifest.permission.READ_PHONE_NUMBERS,
            Manifest.permission.CALL_PHONE,
            Manifest.permission.ANSWER_PHONE_CALLS,
            Manifest.permission.READ_CALL_LOG,
            Manifest.permission.WRITE_CALL_LOG,
            Manifest.permission.READ_CONTACTS,
            Manifest.permission.WRITE_CONTACTS
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            needed.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        val missing = needed.filter { !repo.hasPermission(it) }
        if (missing.isNotEmpty()) {
            permLauncher.launch(missing.toTypedArray())
        }
        requestRole(RoleManager.ROLE_CALL_SCREENING)
    }

    private fun requestRole(roleName: String) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val rm = getSystemService(RoleManager::class.java)
            if (rm != null && rm.isRoleAvailable(roleName) && !rm.isRoleHeld(roleName)) {
                roleLauncher.launch(rm.createRequestRoleIntent(roleName))
            }
        } else if (roleName == RoleManager.ROLE_DIALER) {
            val intent = Intent(TelecomManager.ACTION_CHANGE_DEFAULT_DIALER).apply {
                putExtra(TelecomManager.EXTRA_CHANGE_DEFAULT_DIALER_PACKAGE_NAME, packageName)
            }
            roleLauncher.launch(intent)
        }
    }

    private fun dp(v: Float): Int = (v * resources.displayMetrics.density).toInt()
    private fun dpf(v: Float): Float = v * resources.displayMetrics.density

    private fun triggerHaptic() {
        rootContainer.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
        try {
            val vib = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                (getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            }
            vib?.vibrate(VibrationEffect.createOneShot(14L, 70))
        } catch (_: Throwable) {
        }
    }

    private fun rebuildShell() {
        val d = resources.displayMetrics.density
        palette = UnifiedGlassTokens.buildPalette(this, prefs)

        rootContainer = FrameLayout(this).apply {
            background = UnifiedGlassTokens.screenBackdrop(palette)
        }

        // Top Punch-Hole Dynamic Glass Capsule (36dp height, 18dp radius)
        dynamicCapsuleView = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(dp(14f), 0, dp(14f), 0)
            background = UnifiedGlassTokens.squircleGlassCard(palette, d, radiusDp = 18f)
        }
        dynamicCapsuleText = TextView(this).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setTextColor(palette.textPrimary)
        }
        dynamicCapsuleView.addView(dynamicCapsuleText)
        updateDynamicCapsuleStatus()

        val capsuleLp = FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.WRAP_CONTENT,
            dp(34f),
            Gravity.TOP or Gravity.CENTER_HORIZONTAL
        ).apply {
            topMargin = dp(8f)
        }

        // Main Content Host
        pageHost = FrameLayout(this)
        val pageLp = FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.MATCH_PARENT
        ).apply {
            topMargin = dp(48f)
            bottomMargin = dp(84f)
        }

        // Floating 26dp Liquid Glass Bottom Navigation Capsule
        bottomDock = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(dp(6f), dp(5f), dp(6f), dp(5f))
            background = UnifiedGlassTokens.floatingDockCapsule(palette, d, radiusDp = 26f)
            elevation = dpf(8f)
        }

        val tabs = listOf(
            "⊞" to "Bàn phím",
            "◷" to "Gần đây",
            "👤" to "Danh bạ",
            "🛡" to "Khiên"
        )
        navTabViews.clear()
        navTabLabels.clear()

        tabs.forEachIndexed { idx, (iconChar, title) ->
            val tabBox = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f)
                setOnClickListener {
                    triggerHaptic()
                    currentTab = idx
                    updateBottomDockSelection()
                    renderCurrentTab()
                }
            }
            val tvIcon = TextView(this).apply {
                text = iconChar
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
                gravity = Gravity.CENTER
                setTextColor(palette.textPrimary)
            }
            val tvLabel = TextView(this).apply {
                text = title
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                gravity = Gravity.CENTER
            }
            tabBox.addView(tvIcon)
            tabBox.addView(tvLabel)
            navTabViews.add(tabBox)
            navTabLabels.add(tvLabel)
            bottomDock.addView(tabBox)
        }

        val dockLp = FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            dp(62f),
            Gravity.BOTTOM
        ).apply {
            marginStart = dp(16f)
            marginEnd = dp(16f)
            bottomMargin = dp(12f)
        }

        rootContainer.addView(pageHost, pageLp)
        rootContainer.addView(dynamicCapsuleView, capsuleLp)
        rootContainer.addView(bottomDock, dockLp)

        ViewCompat.setOnApplyWindowInsetsListener(rootContainer) { _, insets ->
            val sysBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            capsuleLp.topMargin = sysBars.top + dp(6f)
            pageLp.topMargin = sysBars.top + dp(46f)
            pageLp.bottomMargin = sysBars.bottom + dp(82f)
            dockLp.bottomMargin = sysBars.bottom + dp(10f)
            insets
        }

        setContentView(rootContainer)
        updateBottomDockSelection()
        renderCurrentTab()
    }

    private fun updateDynamicCapsuleStatus() {
        if (!::dynamicCapsuleText.isInitialized) return
        val statusPrefix = if (prefs.shieldEnabled) "🛡 Khiên AI · Đã chặn ${prefs.blockedSpamCount}" else "🛡 Khiên AI · Tạm tắt"
        dynamicCapsuleText.text = statusPrefix
    }

    private fun updateBottomDockSelection() {
        val d = resources.displayMetrics.density
        navTabViews.forEachIndexed { idx, box ->
            val selected = idx == currentTab
            box.background = if (selected) {
                UnifiedGlassTokens.squircleGlassCard(
                    palette = palette,
                    density = d,
                    radiusDp = 20f,
                    tintColor = palette.accentCobalt,
                    activeStrokeColor = palette.accentCobalt
                )
            } else null
            navTabLabels[idx].setTextColor(if (selected) palette.textPrimary else palette.textSecondary)
        }
    }

    private fun renderCurrentTab() {
        pageHost.removeAllViews()
        when (currentTab) {
            0 -> pageHost.addView(buildSymmetricalKeypadScreen())
            1 -> pageHost.addView(buildRecentCallsScreen())
            2 -> pageHost.addView(buildContactsScreen())
            3 -> pageHost.addView(buildShieldAndGesturesScreen())
        }
    }

    // =========================================================================
    // SCREEN 1: BILATERALLY SYMMETRICAL T9 DUAL-SIM LIQUID GLASS KEYPAD
    // =========================================================================
    private fun buildSymmetricalKeypadScreen(): View {
        val d = resources.displayMetrics.density
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            setPadding(dp(18f), dp(8f), dp(18f), dp(6f))
        }

        // Top Dialed Number Display (Tabular Numerals)
        val tvDigits = TextView(this).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 33f)
            typeface = Typeface.create("sans-serif-light", Typeface.NORMAL)
            letterSpacing = 0.04f
            setTextColor(palette.textPrimary)
            gravity = Gravity.CENTER
            maxLines = 1
            text = if (dialedDigits.isEmpty()) "" else VietnamesePhoneClassifier.formatDisplayNumber(dialedDigits.toString())
        }

        // T9 Contact Match / Clipboard Suggestion Pill
        val matchPill = TextView(this).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setTextColor(palette.textPrimary)
            gravity = Gravity.CENTER
            setPadding(dp(14f), dp(6f), dp(14f), dp(6f))
            background = UnifiedGlassTokens.squircleGlassCard(palette, d, radiusDp = 16f)
        }

        fun refreshDialDisplay() {
            val raw = dialedDigits.toString()
            tvDigits.text = if (raw.isEmpty()) "Nhập số hoặc tên T9" else VietnamesePhoneClassifier.formatDisplayNumber(raw)
            tvDigits.setTextColor(if (raw.isEmpty()) palette.textSecondary else palette.textPrimary)
            tvDigits.setTextSize(TypedValue.COMPLEX_UNIT_SP, if (raw.isEmpty()) 20f else 32f)

            if (raw.isEmpty()) {
                val clip = getClipboardPhoneNumber()
                if (clip != null) {
                    matchPill.visibility = View.VISIBLE
                    matchPill.text = "📋 Dán số: ${VietnamesePhoneClassifier.formatDisplayNumber(clip)}"
                    matchPill.setOnClickListener {
                        triggerHaptic()
                        dialedDigits.clear().append(clip)
                        refreshDialDisplay()
                    }
                } else {
                    matchPill.visibility = View.INVISIBLE
                }
            } else {
                val matched = cachedContacts.firstOrNull {
                    VietnameseT9Matcher.matches(raw, it.normalizedNumber, it.t9Digits)
                }
                if (matched != null) {
                    matchPill.visibility = View.VISIBLE
                    matchPill.text = "👤 ${matched.name} · ${matched.phoneNumber}"
                    matchPill.setOnClickListener {
                        triggerHaptic()
                        dialedDigits.clear().append(matched.normalizedNumber)
                        refreshDialDisplay()
                    }
                } else {
                    val carrier = VietnamesePhoneClassifier.detectVietnameseCarrier(
                        VietnamesePhoneClassifier.normalizeNumber(raw)
                    )
                    matchPill.visibility = View.VISIBLE
                    matchPill.text = "📡 $carrier"
                    matchPill.setOnClickListener(null)
                }
            }
        }

        val topDisplayBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
            addView(tvDigits)
            addView(matchPill, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(8f) })
        }
        container.addView(topDisplayBox)

        // 3x4 Symmetrical Squircle Liquid Glass Keypad Grid
        val rows = listOf(
            listOf("1" to "∞", "2" to "ABC", "3" to "DEF"),
            listOf("4" to "GHI", "5" to "JKL", "6" to "MNO"),
            listOf("7" to "PQRS", "8" to "TUV", "9" to "WXYZ"),
            listOf("*" to "", "0" to "+", "#" to "")
        )

        val keyHeight = dp(60f)
        val gap = dp(10f)

        for (row in rows) {
            val rowLayout = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    keyHeight
                ).apply { bottomMargin = gap }
            }
            row.forEachIndexed { colIdx, (mainChar, subLetters) ->
                val keyBox = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f).apply {
                        if (colIdx < 2) marginEnd = gap
                    }
                    background = UnifiedGlassTokens.squircleGlassCard(palette, d, radiusDp = 16f)
                    setOnClickListener {
                        triggerHaptic()
                        if (dialedDigits.length < 18) {
                            dialedDigits.append(mainChar)
                            refreshDialDisplay()
                        }
                    }
                    if (mainChar == "0") {
                        setOnLongClickListener {
                            triggerHaptic()
                            dialedDigits.append("+")
                            refreshDialDisplay()
                            true
                        }
                    }
                }
                val tvNum = TextView(this).apply {
                    text = mainChar
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 23f)
                    typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                    setTextColor(palette.textPrimary)
                    gravity = Gravity.CENTER
                }
                keyBox.addView(tvNum)
                if (subLetters.isNotEmpty()) {
                    val tvSub = TextView(this).apply {
                        text = subLetters
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f)
                        letterSpacing = 0.08f
                        setTextColor(palette.textSecondary)
                        gravity = Gravity.CENTER
                    }
                    keyBox.addView(tvSub)
                }
                rowLayout.addView(keyBox)
            }
            container.addView(rowLayout)
        }

        // Bilaterally Symmetrical 3-Column Bottom Action Row: [SIM 1 ▾] — [Gọi] — [⌫]
        val actionRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(56f)
            ).apply { topMargin = dp(2f) }
        }

        val simCount = repo.getSimPhoneAccounts().size
        val btnSim = TextView(this).apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f).apply {
                marginEnd = gap
            }
            gravity = Gravity.CENTER
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setTextColor(palette.textPrimary)
            background = UnifiedGlassTokens.squircleGlassCard(palette, d, radiusDp = 16f)
            fun updateSimText() {
                text = if (simCount >= 2) "SIM ${prefs.preferredSimSlot + 1} ▾" else "SIM 1"
            }
            updateSimText()
            setOnClickListener {
                triggerHaptic()
                if (simCount >= 2) {
                    prefs.preferredSimSlot = if (prefs.preferredSimSlot == 0) 1 else 0
                    updateSimText()
                } else {
                    Toast.makeText(this@MainDialerActivity, "Thiết bị đang sử dụng 1 SIM", Toast.LENGTH_SHORT).show()
                }
            }
        }

        val btnCall = TextView(this).apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f).apply {
                marginEnd = gap
            }
            text = "📞 Gọi"
            gravity = Gravity.CENTER
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(Color.WHITE)
            background = UnifiedGlassTokens.solidPill(palette.accentEmerald, d, radiusDp = 16f)
            setOnClickListener {
                triggerHaptic()
                if (dialedDigits.isEmpty()) {
                    val lastDialed = repo.loadRecentCalls(1).firstOrNull()?.number
                    if (!lastDialed.isNullOrEmpty()) {
                        dialedDigits.append(lastDialed)
                        refreshDialDisplay()
                    }
                } else {
                    repo.placeCall(dialedDigits.toString(), prefs.preferredSimSlot)
                }
            }
        }

        val btnBackspace = TextView(this).apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f)
            text = "⌫"
            gravity = Gravity.CENTER
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
            setTextColor(palette.textPrimary)
            background = UnifiedGlassTokens.squircleGlassCard(palette, d, radiusDp = 16f)
            setOnClickListener {
                triggerHaptic()
                if (dialedDigits.isNotEmpty()) {
                    dialedDigits.deleteCharAt(dialedDigits.length - 1)
                    refreshDialDisplay()
                }
            }
            setOnLongClickListener {
                triggerHaptic()
                dialedDigits.clear()
                refreshDialDisplay()
                true
            }
        }

        actionRow.addView(btnSim)
        actionRow.addView(btnCall)
        actionRow.addView(btnBackspace)
        container.addView(actionRow)

        refreshDialDisplay()
        return container
    }

    private fun getClipboardPhoneNumber(): String? {
        return try {
            val cm = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            val txt = cm?.primaryClip?.getItemAt(0)?.text?.toString()?.trim() ?: return null
            val digits = txt.filter { it.isDigit() || it == '+' }
            if (digits.length in 8..15) digits else null
        } catch (_: Throwable) {
            null
        }
    }

    // =========================================================================
    // SCREEN 2: SMART CALL LOG WITH COLOR-CODED CALLER ID & 1-TAP TAG/LOOKUP
    // =========================================================================
    private fun buildRecentCallsScreen(): View {
        val d = resources.displayMetrics.density
        val wrapper = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16f), dp(4f), dp(16f), 0)
        }

        val tvHeader = TextView(this).apply {
            text = "Điện thoại"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 24f)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(palette.textPrimary)
        }
        wrapper.addView(tvHeader)

        // 3 Equal-Width Filter Pills (Tất cả · Nhỡ · Đã chặn)
        val filterRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(38f)
            ).apply {
                topMargin = dp(10f)
                bottomMargin = dp(10f)
            }
        }

        val listScroll = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        }
        val listContent = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, 0, 0, dp(12f))
        }
        listScroll.addView(listContent)

        val filterNames = listOf("Tất cả", "Nhỡ", "Đã chặn")
        val filterBtns = mutableListOf<TextView>()

        fun populateCallRows() {
            listContent.removeAllViews()
            val allCalls = repo.loadRecentCalls(100)
            val filtered = when (recentFilterIndex) {
                1 -> allCalls.filter { it.callType == android.provider.CallLog.Calls.MISSED_TYPE }
                2 -> allCalls.filter {
                    it.callType == android.provider.CallLog.Calls.BLOCKED_TYPE ||
                        it.assessment.trustLevel == CallerTrustLevel.SCAM_BLOCKED ||
                        it.assessment.trustLevel == CallerTrustLevel.SUSPICIOUS_ANNOY
                }
                else -> allCalls
            }

            if (filtered.isEmpty()) {
                val emptyTv = TextView(this).apply {
                    text = "Chưa có cuộc gọi nào trong mục này."
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                    setTextColor(palette.textSecondary)
                    gravity = Gravity.CENTER
                    setPadding(0, dp(48f), 0, 0)
                }
                listContent.addView(emptyTv)
                return
            }

            for (item in filtered) {
                listContent.addView(buildCallLogCard(item, d))
            }
        }

        filterNames.forEachIndexed { idx, label ->
            val pill = TextView(this).apply {
                text = label
                gravity = Gravity.CENTER
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f).apply {
                    if (idx < 2) marginEnd = dp(8f)
                }
                setOnClickListener {
                    triggerHaptic()
                    recentFilterIndex = idx
                    filterBtns.forEachIndexed { bIdx, btn ->
                        val active = bIdx == recentFilterIndex
                        btn.background = UnifiedGlassTokens.squircleGlassCard(
                            palette, d, radiusDp = 16f,
                            tintColor = if (active) palette.accentCobalt else null,
                            activeStrokeColor = if (active) palette.accentCobalt else null
                        )
                        btn.setTextColor(if (active) palette.textPrimary else palette.textSecondary)
                    }
                    populateCallRows()
                }
            }
            val active = idx == recentFilterIndex
            pill.background = UnifiedGlassTokens.squircleGlassCard(
                palette, d, radiusDp = 16f,
                tintColor = if (active) palette.accentCobalt else null,
                activeStrokeColor = if (active) palette.accentCobalt else null
            )
            pill.setTextColor(if (active) palette.textPrimary else palette.textSecondary)
            filterBtns.add(pill)
            filterRow.addView(pill)
        }

        wrapper.addView(filterRow)
        wrapper.addView(listScroll)
        populateCallRows()
        return wrapper
    }

    private fun buildCallLogCard(item: RecentCallItem, d: Float): View {
        val accent = UnifiedGlassTokens.trustAccentColor(item.assessment.trustLevel, palette)
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14f), dp(12f), dp(14f), dp(12f))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(9f) }
            background = UnifiedGlassTokens.squircleGlassCard(palette, d, radiusDp = 16f)
            setOnClickListener {
                triggerHaptic()
                showCallActionsDialog(item)
            }
        }

        val badgeIcon = TextView(this).apply {
            text = when (item.assessment.trustLevel) {
                CallerTrustLevel.CONTACT -> "👤"
                CallerTrustLevel.VERIFIED_UTILITY -> "✓"
                CallerTrustLevel.SUSPICIOUS_ANNOY -> "⚠"
                CallerTrustLevel.SCAM_BLOCKED -> "⊘"
                CallerTrustLevel.NEUTRAL_UNKNOWN -> "📞"
            }
            gravity = Gravity.CENTER
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            setTextColor(Color.WHITE)
            layoutParams = LinearLayout.LayoutParams(dp(38f), dp(38f)).apply { marginEnd = dp(12f) }
            background = UnifiedGlassTokens.solidPill(accent, d, radiusDp = 19f)
        }

        val textCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }

        val titleTv = TextView(this).apply {
            text = item.cachedName ?: item.assessment.displayNumber
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(palette.textPrimary)
            maxLines = 1
        }

        val statusTv = TextView(this).apply {
            text = item.assessment.categoryLabel
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setTextColor(accent)
            maxLines = 1
        }

        val relTime = DateUtils.getRelativeTimeSpanString(
            item.timestampMs,
            System.currentTimeMillis(),
            DateUtils.MINUTE_IN_MILLIS
        )
        val metaTv = TextView(this).apply {
            text = "$relTime · ${item.simSlotLabel}"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            setTextColor(palette.textSecondary)
        }

        textCol.addView(titleTv)
        textCol.addView(statusTv)
        textCol.addView(metaTv)

        val callBtn = TextView(this).apply {
            text = "📞"
            gravity = Gravity.CENTER
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            layoutParams = LinearLayout.LayoutParams(dp(36f), dp(36f))
            background = UnifiedGlassTokens.squircleGlassCard(palette, d, radiusDp = 18f)
            setOnClickListener {
                triggerHaptic()
                repo.placeCall(item.number, prefs.preferredSimSlot)
            }
        }

        card.addView(badgeIcon)
        card.addView(textCol)
        card.addView(callBtn)
        return card
    }

    private fun showCallActionsDialog(item: RecentCallItem) {
        val norm = item.assessment.normalizedNumber
        val options = arrayOf(
            "📞 Gọi lại (${item.assessment.displayNumber})",
            "🏷 Gắn nhãn phân loại (Lừa đảo / Quảng cáo / Shipper / An toàn)",
            "🚫 Chặn số này ngay",
            "🔍 Tra cứu số trên Web"
        )
        AlertDialog.Builder(this)
            .setTitle(item.cachedName ?: item.assessment.displayNumber)
            .setItems(options) { _, which ->
                when (which) {
                    0 -> repo.placeCall(item.number, prefs.preferredSimSlot)
                    1 -> {
                        startActivity(Intent(this, PostCallTagActivity::class.java).apply {
                            putExtra("raw_number", item.number)
                        })
                    }
                    2 -> {
                        if (norm.isNotEmpty()) {
                            prefs.saveUserTag(norm, "Đã chặn thủ công", CallerTrustLevel.SCAM_BLOCKED)
                            Toast.makeText(this, "Đã chặn ${item.assessment.displayNumber}", Toast.LENGTH_SHORT).show()
                            renderCurrentTab()
                        }
                    }
                    3 -> {
                        val query = Uri.encode("${item.assessment.displayNumber} là số gì lừa đảo")
                        startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/search?q=$query")))
                    }
                }
            }
            .show()
    }

    // =========================================================================
    // SCREEN 3: CONTACTS (WITH VIP FAVORITES)
    // =========================================================================
    private fun buildContactsScreen(): View {
        val d = resources.displayMetrics.density
        val wrapper = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16f), dp(4f), dp(16f), 0)
        }

        val tvTitle = TextView(this).apply {
            text = "Danh bạ"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 24f)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(palette.textPrimary)
        }
        wrapper.addView(tvTitle)

        val searchBox = EditText(this).apply {
            hint = "Tìm tên hoặc số điện thoại..."
            setHintTextColor(palette.textSecondary)
            setTextColor(palette.textPrimary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            setPadding(dp(14f), dp(10f), dp(14f), dp(10f))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = dp(10f)
                bottomMargin = dp(10f)
            }
            background = UnifiedGlassTokens.squircleGlassCard(palette, d, radiusDp = 16f)
        }
        wrapper.addView(searchBox)

        val scroll = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        }
        val listLayout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, 0, 0, dp(12f))
        }
        scroll.addView(listLayout)
        wrapper.addView(scroll)

        fun renderContacts(query: String) {
            listLayout.removeAllViews()
            val cleanQ = VietnameseT9Matcher.stripVietnameseAccents(query.trim())
            val filtered = if (cleanQ.isEmpty()) cachedContacts else cachedContacts.filter {
                VietnameseT9Matcher.stripVietnameseAccents(it.name).contains(cleanQ) ||
                    it.normalizedNumber.contains(cleanQ)
            }
            if (filtered.isEmpty()) {
                val empty = TextView(this).apply {
                    text = "Không tìm thấy liên hệ phù hợp."
                    setTextColor(palette.textSecondary)
                    gravity = Gravity.CENTER
                    setPadding(0, dp(40f), 0, 0)
                }
                listLayout.addView(empty)
                return
            }
            for (c in filtered) {
                val row = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(dp(14f), dp(11f), dp(14f), dp(11f))
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply { bottomMargin = dp(8f) }
                    background = UnifiedGlassTokens.squircleGlassCard(palette, d, radiusDp = 16f)
                    setOnClickListener {
                        triggerHaptic()
                        repo.placeCall(c.normalizedNumber, prefs.preferredSimSlot)
                    }
                }
                val avatar = TextView(this).apply {
                    text = c.name.firstOrNull()?.uppercase() ?: "?"
                    gravity = Gravity.CENTER
                    setTextColor(Color.WHITE)
                    typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                    layoutParams = LinearLayout.LayoutParams(dp(38f), dp(38f)).apply { marginEnd = dp(12f) }
                    background = UnifiedGlassTokens.solidPill(
                        if (c.isStarred) palette.accentAmber else palette.accentCobalt,
                        d,
                        radiusDp = 19f
                    )
                }
                val col = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                }
                col.addView(TextView(this).apply {
                    text = if (c.isStarred) "★ ${c.name}" else c.name
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
                    typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                    setTextColor(palette.textPrimary)
                })
                col.addView(TextView(this).apply {
                    text = c.phoneNumber
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                    setTextColor(palette.textSecondary)
                })
                row.addView(avatar)
                row.addView(col)
                listLayout.addView(row)
            }
        }

        searchBox.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) = renderContacts(s?.toString() ?: "")
        })

        renderContacts("")
        return wrapper
    }

    // =========================================================================
    // SCREEN 4: AI SPAM SHIELD, 7 SMART GESTURES, COLOROS GUARD & GLASS STUDIO
    // =========================================================================
    private fun buildShieldAndGesturesScreen(): View {
        val d = resources.displayMetrics.density
        val scroll = ScrollView(this).apply {
            setPadding(dp(16f), dp(4f), dp(16f), dp(14f))
        }
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }

        col.addView(TextView(this).apply {
            text = "Khiên & Cử chỉ"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 24f)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(palette.textPrimary)
        })

        // Section A: Shield Profiles (Tiêu chuẩn · Tập trung/Đêm · Chặn tối đa)
        col.addView(sectionHeader("MỨC ĐỘ BẢO VỆ KHIÊN AI"))
        val profileCards = mutableListOf<LinearLayout>()
        ShieldProfile.entries.forEach { prof ->
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(14f), dp(11f), dp(14f), dp(11f))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(8f) }
                setOnClickListener {
                    triggerHaptic()
                    prefs.shieldProfile = prof
                    profileCards.forEachIndexed { idx, c ->
                        val active = ShieldProfile.entries[idx] == prefs.shieldProfile
                        c.background = UnifiedGlassTokens.squircleGlassCard(
                            palette, d, radiusDp = 16f,
                            tintColor = if (active) palette.accentCobalt else null,
                            activeStrokeColor = if (active) palette.accentCobalt else null
                        )
                    }
                }
            }
            val active = prof == prefs.shieldProfile
            card.background = UnifiedGlassTokens.squircleGlassCard(
                palette, d, radiusDp = 16f,
                tintColor = if (active) palette.accentCobalt else null,
                activeStrokeColor = if (active) palette.accentCobalt else null
            )
            card.addView(TextView(this).apply {
                text = prof.title
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
                typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                setTextColor(palette.textPrimary)
            })
            card.addView(TextView(this).apply {
                text = prof.subtitle
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                setTextColor(palette.textSecondary)
            })
            profileCards.add(card)
            col.addView(card)
        }

        // Section B: Spam Filter Rules
        col.addView(sectionHeader("BỘ LỌC RÁC & VƯỢT RÀO KHẨN CẤP"))
        col.addView(buildSwitchCard(
            title = "Bật Khiên chặn spam tự động",
            subtitle = "Phân tích <10ms & từ chối cuộc gọi rác trước khi đổ chuông",
            checked = prefs.shieldEnabled
        ) { prefs.shieldEnabled = it; updateDynamicCapsuleStatus() })

        col.addView(buildSwitchCard(
            title = "Chặn đầu số quốc tế Wangiri",
            subtitle = "Tự động từ chối cuộc gọi nháy máy lừa đảo từ nước ngoài",
            checked = prefs.blockInternationalWangiri
        ) { prefs.blockInternationalWangiri = it })

        col.addView(buildSwitchCard(
            title = "Gọi lặp 2 lần vượt rào (Emergency Bypass)",
            subtitle = "Cho phép số lạ đổ chuông nếu gọi lại lần 2 trong 3 phút",
            checked = prefs.emergencyRepeatBypass
        ) { prefs.emergencyRepeatBypass = it })

        // Custom Blocked Prefixes
        val prefixCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14f), dp(12f), dp(14f), dp(12f))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(8f) }
            background = UnifiedGlassTokens.squircleGlassCard(palette, d, radiusDp = 16f)
        }
        val tvPrefixes = TextView(this).apply {
            text = "Đầu số tự chặn: ${prefs.getBlockedPrefixes().joinToString("  ·  ") { "$it*" }}"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setTextColor(palette.textPrimary)
        }
        val btnAddPrefix = TextView(this).apply {
            text = "+ Thêm đầu số chặn (ví dụ 024730)"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(palette.accentCobalt)
            setPadding(0, dp(8f), 0, 0)
            setOnClickListener {
                val input = EditText(this@MainDialerActivity).apply { hint = "Nhập 3-6 chữ số đầu..." }
                AlertDialog.Builder(this@MainDialerActivity)
                    .setTitle("Thêm dải đầu số tự chặn")
                    .setView(input)
                    .setPositiveButton("Chặn") { _, _ ->
                        prefs.addBlockedPrefix(input.text.toString())
                        tvPrefixes.text = "Đầu số tự chặn: ${prefs.getBlockedPrefixes().joinToString("  ·  ") { "$it*" }}"
                    }
                    .setNegativeButton("Hủy", null)
                    .show()
            }
        }
        prefixCard.addView(tvPrefixes)
        prefixCard.addView(btnAddPrefix)
        col.addView(prefixCard)

        // Section C: 7 Smart Sensor Gestures
        col.addView(sectionHeader("7 CỬ CHỈ CẢM BIẾN CUỘC GỌI THÔNG MINH"))
        col.addView(buildSwitchCard(
            title = "1. Lật úp tắt tiếng chuông",
            subtitle = "Úp mặt điện thoại xuống bàn để tắt chuông & rung ngay",
            checked = prefs.gestureFlipToSilence
        ) { prefs.gestureFlipToSilence = it })

        col.addView(buildSwitchCard(
            title = "2. Đưa lên tai tự động bắt máy",
            subtitle = "Tự động nghe máy khi nhấc điện thoại áp lên tai",
            checked = prefs.gestureRaiseToAnswer
        ) { prefs.gestureRaiseToAnswer = it })

        col.addView(buildSwitchCard(
            title = "3. Cầm lên giảm âm lượng chuông",
            subtitle = "Hạ nhỏ âm chuông ngay khi bạn nhấc máy khỏi bàn",
            checked = prefs.gesturePickupReduceRing
        ) { prefs.gesturePickupReduceRing = it })

        col.addView(buildSwitchCard(
            title = "4. Tự bật loa ngoài khi đặt phẳng",
            subtitle = "Đặt máy xuống bàn tự bật loa ngoài, đưa lên tai về loa thoại",
            checked = prefs.gestureSmartSpeakerFlat
        ) { prefs.gestureSmartSpeakerFlat = it })

        col.addView(buildSwitchCard(
            title = "5. Lắc nhẹ cổ tay để từ chối",
            subtitle = "Lắc ngang 2 nhịp để từ chối nhanh khi tay ướt",
            checked = prefs.gestureShakeToDecline
        ) { prefs.gestureShakeToDecline = it })

        col.addView(buildSwitchCard(
            title = "6. Chống chạm nhầm trong túi quần",
            subtitle = "Khóa vuốt trả lời khi cảm biến tiệm cận bị che trong túi",
            checked = prefs.gesturePocketGuard
        ) { prefs.gesturePocketGuard = it })

        col.addView(buildSwitchCard(
            title = "7. Phím cứng tắt tiếng / từ chối nhanh",
            subtitle = "Bấm Giảm âm lượng tắt chuông, bấm đúp Nguồn từ chối",
            checked = prefs.gestureHardwareKeyQuickSilence
        ) { prefs.gestureHardwareKeyQuickSilence = it })

        // Section D: ColorOS 17 Permission Guard (4 System Checks)
        col.addView(sectionHeader("KIỂM TRA 4 QUYỀN HỆ THỐNG COLOROS 17"))
        col.addView(buildColorOsPermissionGuardCard(d))

        // Section E: Unified Liquid Glass Appearance, JSON Backup & GitHub Updater
        col.addView(sectionHeader("CHẤT LIỆU KÍNH & SAO LƯU / CẬP NHẬT"))
        col.addView(buildAppearanceAndBackupCard(d))

        scroll.addView(col)
        return scroll
    }

    private fun sectionHeader(title: String): TextView =
        TextView(this).apply {
            text = title
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            letterSpacing = 0.06f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(palette.textSecondary)
            setPadding(dp(2f), dp(14f), 0, dp(6f))
        }

    private fun buildSwitchCard(
        title: String,
        subtitle: String,
        checked: Boolean,
        onChanged: (Boolean) -> Unit
    ): View {
        val d = resources.displayMetrics.density
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14f), dp(11f), dp(14f), dp(11f))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(8f) }
            background = UnifiedGlassTokens.squircleGlassCard(palette, d, radiusDp = 16f)
        }
        val textCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = dp(10f)
            }
        }
        textCol.addView(TextView(this).apply {
            text = title
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(palette.textPrimary)
        })
        textCol.addView(TextView(this).apply {
            text = subtitle
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            setTextColor(palette.textSecondary)
        })
        val sw = Switch(this).apply {
            isChecked = checked
            setOnCheckedChangeListener { _, isChecked ->
                triggerHaptic()
                onChanged(isChecked)
            }
        }
        row.addView(textCol)
        row.addView(sw)
        return row
    }

    private fun buildColorOsPermissionGuardCard(d: Float): View {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14f), dp(12f), dp(14f), dp(12f))
            background = UnifiedGlassTokens.squircleGlassCard(palette, d, radiusDp = 16f)
        }

        val rm = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) getSystemService(RoleManager::class.java) else null
        val isDialerHeld = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            rm?.isRoleHeld(RoleManager.ROLE_DIALER) == true
        } else {
            (getSystemService(Context.TELECOM_SERVICE) as? TelecomManager)?.defaultDialerPackage == packageName
        }
        val isScreeningHeld = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            rm?.isRoleHeld(RoleManager.ROLE_CALL_SCREENING) == true
        } else true
        val canOverlay = Settings.canDrawOverlays(this)
        val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager
        val ignoringBattery = pm?.isIgnoringBatteryOptimizations(packageName) == true

        val checks = listOf(
            Triple("Trình gọi điện mặc định (ROLE_DIALER)", isDialerHeld) {
                requestRole(RoleManager.ROLE_DIALER)
            },
            Triple("Dịch vụ lọc cuộc gọi rác (CALL_SCREENING)", isScreeningHeld) {
                requestRole(RoleManager.ROLE_CALL_SCREENING)
            },
            Triple("Hiển thị trên màn hình khóa & cửa sổ nổi", canOverlay) {
                startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
            },
            Triple("Tắt tối ưu hóa pin (Giữ chạy nền ColorOS)", ignoringBattery) {
                startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName")))
            }
        )

        checks.forEachIndexed { idx, (label, ok, fixAction) ->
            val line = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, dp(6f), 0, dp(6f))
                setOnClickListener { if (!ok) fixAction() }
            }
            line.addView(TextView(this).apply {
                text = label
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                setTextColor(palette.textPrimary)
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            })
            line.addView(TextView(this).apply {
                text = if (ok) "✓ Đã cấp" else "Cấp quyền ›"
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                setTextColor(if (ok) palette.accentEmerald else palette.accentAmber)
            })
            card.addView(line)
            if (idx < checks.lastIndex) {
                card.addView(View(this).apply {
                    layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 1)
                    setBackgroundColor(palette.surfaceRim)
                })
            }
        }
        return card
    }

    private fun buildAppearanceAndBackupCard(d: Float): View {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14f), dp(12f), dp(14f), dp(12f))
            background = UnifiedGlassTokens.squircleGlassCard(palette, d, radiusDp = 16f)
        }

        // Theme Mode Pills
        val modeRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(36f)
            ).apply { bottomMargin = dp(10f) }
        }
        GlassThemeMode.entries.forEachIndexed { idx, mode ->
            val btn = TextView(this).apply {
                text = mode.label
                gravity = Gravity.CENTER
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f).apply {
                    if (idx < 2) marginEnd = dp(6f)
                }
                val active = prefs.glassThemeMode == mode
                background = UnifiedGlassTokens.squircleGlassCard(
                    palette, d, radiusDp = 14f,
                    tintColor = if (active) palette.accentCobalt else null,
                    activeStrokeColor = if (active) palette.accentCobalt else null
                )
                setTextColor(if (active) palette.textPrimary else palette.textSecondary)
                setOnClickListener {
                    triggerHaptic()
                    prefs.glassThemeMode = mode
                    rebuildShell()
                }
            }
            modeRow.addView(btn)
        }
        card.addView(modeRow)

        // Opacity Slider
        val tvOpacity = TextView(this).apply {
            text = "Độ mờ nền kính: ${prefs.glassOpacityPct}%"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            setTextColor(palette.textPrimary)
        }
        val sbOpacity = SeekBar(this).apply {
            max = 75
            progress = prefs.glassOpacityPct - 20
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, p: Int, fromUser: Boolean) {
                    val v = 20 + p
                    prefs.glassOpacityPct = v
                    tvOpacity.text = "Độ mờ nền kính: $v%"
                }
                override fun onStartTrackingTouch(sb: SeekBar?) = Unit
                override fun onStopTrackingTouch(sb: SeekBar?) { rebuildShell() }
            })
        }
        card.addView(tvOpacity)
        card.addView(sbOpacity)

        // Blur Slider
        val tvBlur = TextView(this).apply {
            text = "Độ nhòe kính (GPU Blur): ${prefs.glassBlurRadius}px"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            setTextColor(palette.textPrimary)
        }
        val sbBlur = SeekBar(this).apply {
            max = 80
            progress = prefs.glassBlurRadius
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, p: Int, fromUser: Boolean) {
                    prefs.glassBlurRadius = p
                    tvBlur.text = "Độ nhòe kính (GPU Blur): ${p}px"
                }
                override fun onStartTrackingTouch(sb: SeekBar?) = Unit
                override fun onStopTrackingTouch(sb: SeekBar?) { rebuildShell() }
            })
        }
        card.addView(tvBlur)
        card.addView(sbBlur)

        // JSON Backup & Restore + GitHub Releases APK Updater
        val backupRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(40f)
            ).apply { topMargin = dp(8f) }
        }
        val btnExport = TextView(this).apply {
            text = "📤 Xuất JSON"
            gravity = Gravity.CENTER
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            setTextColor(palette.textPrimary)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f).apply { marginEnd = dp(8f) }
            background = UnifiedGlassTokens.squircleGlassCard(palette, d, radiusDp = 14f)
            setOnClickListener {
                exportBackupLauncher.launch("coloros17_dialer_backup.json")
            }
        }
        val btnImport = TextView(this).apply {
            text = "📥 Khôi phục JSON"
            gravity = Gravity.CENTER
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            setTextColor(palette.textPrimary)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f)
            background = UnifiedGlassTokens.squircleGlassCard(palette, d, radiusDp = 14f)
            setOnClickListener {
                importBackupLauncher.launch(arrayOf("application/json", "*/*"))
            }
        }
        backupRow.addView(btnExport)
        backupRow.addView(btnImport)
        card.addView(backupRow)

        val btnUpdate = TextView(this).apply {
            text = "🔄 Kiểm tra cập nhật đè từ GitHub Releases"
            gravity = Gravity.CENTER
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(palette.accentCobalt)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(40f)
            ).apply { topMargin = dp(8f) }
            background = UnifiedGlassTokens.squircleGlassCard(palette, d, radiusDp = 14f)
            setOnClickListener {
                text = "⏳ Đang kiểm tra bản phát hành mới..."
                InAppUpdateManager.checkLatestRelease { res ->
                    res.onSuccess { rel ->
                        val curCode = packageManager.getPackageInfo(packageName, 0).longVersionCode.toInt()
                        if (rel.versionCode > curCode && rel.apkDownloadUrl.isNotEmpty()) {
                            text = "⬇ Tải & Cài đè ${rel.tagName}"
                            InAppUpdateManager.downloadAndPromptInstall(this@MainDialerActivity, rel.apkDownloadUrl) { _, msg ->
                                Toast.makeText(this@MainDialerActivity, msg, Toast.LENGTH_LONG).show()
                            }
                        } else {
                            text = "✓ Đang dùng bản mới nhất (${rel.tagName})"
                        }
                    }.onFailure {
                        text = "🔄 Kiểm tra cập nhật đè từ GitHub Releases"
                        Toast.makeText(this@MainDialerActivity, "Chưa có bản Release mới trên GitHub.", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }
        card.addView(btnUpdate)
        return card
    }
}
