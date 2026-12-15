package com.example.coloros17dialer.ui

import android.Manifest
import android.app.role.RoleManager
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
import android.provider.CallLog
import android.content.pm.PackageManager
import android.provider.Settings
import java.util.concurrent.Executors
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
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import com.example.coloros17dialer.R
import com.example.coloros17dialer.core.data.CallLogGrouper
import com.example.coloros17dialer.core.data.SystemBlockedNumberSync
import com.example.coloros17dialer.core.data.TelecomRepository
import com.example.coloros17dialer.core.model.CallerTrustLevel
import com.example.coloros17dialer.core.model.ContactItem
import com.example.coloros17dialer.core.model.GlassThemeMode
import com.example.coloros17dialer.core.model.GroupedRecentCall
import com.example.coloros17dialer.core.model.ShieldProfile
import com.example.coloros17dialer.core.spam.ShieldScheduleEvaluator
import com.example.coloros17dialer.core.spam.CommunitySpamDbManager
import com.example.coloros17dialer.core.spam.VietnamesePhoneClassifier
import com.example.coloros17dialer.core.util.ZaloLauncher
import com.example.coloros17dialer.core.storage.DialerPrefs
import com.example.coloros17dialer.core.t9.VietnameseT9Matcher
import com.example.coloros17dialer.core.update.InAppUpdateManager
import com.example.coloros17dialer.ui.glass.LiquidGlassBottomSheet
import com.example.coloros17dialer.ui.glass.LiquidGlassSlider
import com.example.coloros17dialer.ui.glass.LiquidGlassSwitch
import com.example.coloros17dialer.ui.glass.UnifiedGlassTokens

class MainDialerActivity : AppCompatActivity() {

    private lateinit var prefs: DialerPrefs
    private lateinit var repo: TelecomRepository
    private lateinit var palette: UnifiedGlassTokens.Palette

    private lateinit var rootFrame: FrameLayout
    private lateinit var shellColumn: LinearLayout
    private lateinit var dynamicCapsuleView: LinearLayout
    private lateinit var dynamicCapsuleText: TextView
    private lateinit var dynamicCapsuleIcon: ImageView
    private lateinit var pageHost: FrameLayout
    private lateinit var bottomDock: LinearLayout

    private var currentTab = 0
    private val dialedDigits = StringBuilder()
    private var cachedContacts: List<ContactItem> = emptyList()
    private var recentFilterIndex = 0
    private var recentSearchQuery = ""
    private val expandedAccordions = mutableSetOf<String>()
    private val bgSyncExecutor = Executors.newSingleThreadExecutor()
    private var lastAutoSyncMs = 0L

    private val navTabViews = mutableListOf<LinearLayout>()
    private val navTabIcons = mutableListOf<ImageView>()
    private val navTabLabels = mutableListOf<TextView>()

    private val roleLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { renderCurrentTab() }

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

    private val importCommunityDbLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            try {
                val txt = contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() } ?: ""
                CommunitySpamDbManager.importFromJsonText(this, txt).onSuccess { db ->
                    Toast.makeText(
                        this,
                        "Đã nạp kho Spam v${db.version} (${db.totalSpamRules} luật rác, ${db.verifiedUtilities.size} đơn vị xác minh)",
                        Toast.LENGTH_LONG
                    ).show()
                    renderCurrentTab()
                }.onFailure { err ->
                    Toast.makeText(this, "Tệp JSON không hợp lệ: ${err.message}", Toast.LENGTH_LONG).show()
                }
            } catch (t: Throwable) {
                Toast.makeText(this, "Lỗi đọc tệp: ${t.message}", Toast.LENGTH_SHORT).show()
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

    override fun onDestroy() {
        bgSyncExecutor.shutdownNow()
        super.onDestroy()
    }

    override fun onResume() {
        super.onResume()
        val nowMs = System.currentTimeMillis()
        if (prefs.autoSyncSystemBlocked && nowMs - lastAutoSyncMs > 60_000L && SystemBlockedNumberSync.canAccess(this)) {
            lastAutoSyncMs = nowMs
            bgSyncExecutor.execute {
                try {
                    SystemBlockedNumberSync.syncTwoWay(this@MainDialerActivity)
                } catch (_: Throwable) {
                }
            }
        }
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

    private fun vecIcon(resId: Int, sizeDp: Float, tintColor: Int): ImageView =
        ImageView(this).apply {
            setImageResource(resId)
            setColorFilter(tintColor)
            scaleType = ImageView.ScaleType.FIT_CENTER
            layoutParams = LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp))
        }

    private fun triggerHaptic() {
        if (::rootFrame.isInitialized) {
            rootFrame.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
        }
        try {
            val vib = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                (getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            }
            vib?.vibrate(VibrationEffect.createOneShot(12L, 65))
        } catch (_: Throwable) {
        }
    }

    private fun rebuildShell() {
        val d = resources.displayMetrics.density
        palette = UnifiedGlassTokens.buildPalette(this, prefs)

        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = !palette.isDark
            isAppearanceLightNavigationBars = !palette.isDark
        }

        rootFrame = FrameLayout(this).apply {
            background = UnifiedGlassTokens.screenBackdrop(palette)
        }

        shellColumn = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
            setPadding(0, dp(36f), 0, dp(14f))
        }

        // 1. Top Dynamic Liquid Glass Capsule (Cleanly inset below status bar)
        val capsuleHost = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = dp(6f)
                bottomMargin = dp(4f)
            }
        }
        dynamicCapsuleView = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14f), 0, dp(14f), 0)
            background = UnifiedGlassTokens.glassCard(palette, d, radiusDp = 17f, isCapsuleDock = true)
            elevation = dpf(4f)
        }
        dynamicCapsuleIcon = vecIcon(R.drawable.ic_shield_filled, 14f, palette.accentCobalt).apply {
            (layoutParams as LinearLayout.LayoutParams).marginEnd = dp(7f)
        }
        dynamicCapsuleText = TextView(this).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setTextColor(palette.textPrimary)
        }
        dynamicCapsuleView.addView(dynamicCapsuleIcon)
        dynamicCapsuleView.addView(dynamicCapsuleText)
        capsuleHost.addView(
            dynamicCapsuleView,
            FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, dp(32f), Gravity.CENTER)
        )
        updateDynamicCapsuleStatus()

        // 2. Main Page Content Host
        pageHost = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        }

        // 3. Floating 28dp Liquid Glass Bottom Navigation Capsule
        bottomDock = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(dp(6f), dp(5f), dp(6f), dp(5f))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(62f)
            ).apply {
                marginStart = dp(16f)
                marginEnd = dp(16f)
                topMargin = dp(8f)
                bottomMargin = dp(4f)
            }
            background = UnifiedGlassTokens.glassCard(palette, d, radiusDp = 28f, isCapsuleDock = true)
            elevation = dpf(10f)
        }

        val tabs = listOf(
            R.drawable.ic_nav_keypad to "Bàn phím",
            R.drawable.ic_nav_recents to "Gần đây",
            R.drawable.ic_nav_contacts to "Danh bạ",
            R.drawable.ic_nav_shield to "Khiên"
        )
        navTabViews.clear()
        navTabIcons.clear()
        navTabLabels.clear()

        tabs.forEachIndexed { idx, (iconRes, title) ->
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
            val iv = vecIcon(iconRes, 20f, palette.textSecondary)
            val tvLabel = TextView(this).apply {
                text = title
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                gravity = Gravity.CENTER
                setPadding(0, dp(3f), 0, 0)
            }
            tabBox.addView(iv)
            tabBox.addView(tvLabel)
            navTabViews.add(tabBox)
            navTabIcons.add(iv)
            navTabLabels.add(tvLabel)
            bottomDock.addView(tabBox)
        }

        shellColumn.addView(capsuleHost)
        shellColumn.addView(pageHost)
        shellColumn.addView(bottomDock)
        rootFrame.addView(shellColumn)

        ViewCompat.setOnApplyWindowInsetsListener(rootFrame) { _, insets ->
            val sysBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            shellColumn.setPadding(0, sysBars.top, 0, sysBars.bottom + dp(6f))
            shellColumn.requestLayout()
            insets
        }

        setContentView(rootFrame)
        ViewCompat.requestApplyInsets(rootFrame)
        updateBottomDockSelection()
        renderCurrentTab()
    }

    private fun updateDynamicCapsuleStatus() {
        if (!::dynamicCapsuleText.isInitialized) return
        if (prefs.shieldEnabled) {
            val schedActive = ShieldScheduleEvaluator.isScheduleActiveNow(prefs.getScheduleConfig())
            dynamicCapsuleIcon.setColorFilter(if (schedActive) palette.accentEmerald else palette.accentCobalt)
            dynamicCapsuleText.text = when {
                schedActive -> "Khiên AI · Hẹn giờ Tập trung"
                currentTab == 3 -> "Khiên AI · Đang bảo vệ"
                else -> "Khiên AI · Đã chặn ${prefs.blockedSpamCount}"
            }
        } else {
            dynamicCapsuleIcon.setColorFilter(palette.textMuted)
            dynamicCapsuleText.text = "Khiên AI · Tạm tắt"
        }
    }

    private fun updateBottomDockSelection() {
        val d = resources.displayMetrics.density
        navTabViews.forEachIndexed { idx, box ->
            val selected = idx == currentTab
            box.background = if (selected) {
                UnifiedGlassTokens.glassCard(
                    palette = palette,
                    density = d,
                    radiusDp = 22f,
                    tintColor = palette.accentCobalt,
                    tintStrength = 0.28f
                )
            } else null
            navTabIcons[idx].setColorFilter(if (selected) palette.textPrimary else palette.textMuted)
            navTabLabels[idx].setTextColor(if (selected) palette.textPrimary else palette.textMuted)
        }
        updateDynamicCapsuleStatus()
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
    // TAB 1: SYMMETRICAL COLOROS 17 LIQUID GLASS T9 KEYPAD
    // =========================================================================
    private fun buildSymmetricalKeypadScreen(): View {
        val d = resources.displayMetrics.density
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            setPadding(dp(18f), dp(4f), dp(18f), dp(4f))
        }

        val tvDigits = TextView(this).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 35f)
            typeface = Typeface.create("sans-serif-light", Typeface.NORMAL)
            letterSpacing = 0.04f
            setTextColor(palette.textPrimary)
            gravity = Gravity.CENTER
            maxLines = 1
        }

        val matchPill = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(dp(14f), dp(6f), dp(14f), dp(6f))
            background = UnifiedGlassTokens.glassCard(palette, d, radiusDp = 16f)
        }
        val matchIcon = vecIcon(R.drawable.ic_nav_contacts, 14f, palette.accentCobalt).apply {
            (layoutParams as LinearLayout.LayoutParams).marginEnd = dp(6f)
        }
        val matchText = TextView(this).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setTextColor(palette.textPrimary)
        }
        matchPill.addView(matchIcon)
        matchPill.addView(matchText)

        fun refreshDialDisplay() {
            val raw = dialedDigits.toString()
            if (raw.isEmpty()) {
                tvDigits.text = ""
                val clip = getClipboardPhoneNumber()
                if (clip != null) {
                    matchPill.visibility = View.VISIBLE
                    matchIcon.setImageResource(R.drawable.ic_phone_outline)
                    matchText.text = "Dán số: ${VietnamesePhoneClassifier.formatDisplayNumber(clip)}"
                    matchPill.setOnClickListener {
                        triggerHaptic()
                        dialedDigits.clear().append(clip)
                        refreshDialDisplay()
                    }
                } else {
                    matchPill.visibility = View.INVISIBLE
                }
            } else {
                tvDigits.text = VietnamesePhoneClassifier.formatDisplayNumber(raw)
                val matched = cachedContacts.firstOrNull {
                    VietnameseT9Matcher.matches(raw, it.normalizedNumber, it.t9Digits)
                }
                if (matched != null) {
                    matchPill.visibility = View.VISIBLE
                    matchIcon.setImageResource(R.drawable.ic_nav_contacts)
                    matchIcon.setColorFilter(palette.accentCobalt)
                    matchText.text = "${matched.name} · ${matched.phoneNumber}"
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
                    matchIcon.setImageResource(R.drawable.ic_shield_filled)
                    matchIcon.setColorFilter(palette.textSecondary)
                    matchText.text = carrier
                    matchPill.setOnClickListener(null)
                }
            }
        }

        val topDisplay = LinearLayout(this).apply {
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
        container.addView(topDisplay)

        val rows = listOf(
            listOf("1" to "∞", "2" to "ABC", "3" to "DEF"),
            listOf("4" to "GHI", "5" to "JKL", "6" to "MNO"),
            listOf("7" to "PQRS", "8" to "TUV", "9" to "WXYZ"),
            listOf("*" to "", "0" to "+", "#" to "")
        )
        val keyH = dp(60f)
        val gap = dp(10f)

        for (row in rows) {
            val rowView = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    keyH
                ).apply { bottomMargin = gap }
            }
            row.forEachIndexed { colIdx, (numStr, letters) ->
                val keyCard = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f).apply {
                        if (colIdx < 2) marginEnd = gap
                    }
                    background = UnifiedGlassTokens.glassCard(palette, d, radiusDp = 16f)
                    setOnClickListener {
                        triggerHaptic()
                        if (dialedDigits.length < 18) {
                            dialedDigits.append(numStr)
                            refreshDialDisplay()
                        }
                    }
                    if (numStr == "0") {
                        setOnLongClickListener {
                            triggerHaptic()
                            dialedDigits.append("+")
                            refreshDialDisplay()
                            true
                        }
                    } else {
                        val digitInt = numStr.toIntOrNull()
                        if (digitInt != null && digitInt in 2..9) {
                            setOnLongClickListener {
                                triggerHaptic()
                                val entry = prefs.getSpeedDial(digitInt)
                                if (entry != null) {
                                    Toast.makeText(
                                        this@MainDialerActivity,
                                        "Quay số nhanh phím $digitInt: ${entry.name}",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                    repo.placeCall(entry.normalizedNumber, prefs.preferredSimSlot)
                                } else {
                                    showAssignSpeedDialSheet(digitInt)
                                }
                                true
                            }
                        }
                    }
                }
                UnifiedGlassTokens.attachSpringPress(keyCard)

                keyCard.addView(TextView(this).apply {
                    text = numStr
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 24f)
                    typeface = Typeface.create("sans-serif", Typeface.NORMAL)
                    setTextColor(palette.textPrimary)
                    gravity = Gravity.CENTER
                })
                val digitInt = numStr.toIntOrNull()
                val speedEntry = if (digitInt != null && digitInt in 2..9) prefs.getSpeedDial(digitInt) else null
                if (speedEntry != null) {
                    keyCard.addView(TextView(this).apply {
                        text = speedEntry.name.take(9)
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.2f)
                        typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                        setTextColor(palette.accentCobalt)
                        gravity = Gravity.CENTER
                        maxLines = 1
                    })
                } else if (letters.isNotEmpty()) {
                    keyCard.addView(TextView(this).apply {
                        text = letters
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f)
                        letterSpacing = 0.09f
                        setTextColor(palette.textMuted)
                        gravity = Gravity.CENTER
                    })
                }
                rowView.addView(keyCard)
            }
            container.addView(rowView)
        }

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
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setTextColor(palette.textPrimary)
            background = UnifiedGlassTokens.glassCard(palette, d, radiusDp = 18f)
            fun updateLabel() {
                text = if (simCount >= 2) "SIM ${prefs.preferredSimSlot + 1} ▾" else "SIM 1"
            }
            updateLabel()
            setOnClickListener {
                triggerHaptic()
                if (simCount >= 2) {
                    prefs.preferredSimSlot = if (prefs.preferredSimSlot == 0) 1 else 0
                    updateLabel()
                } else {
                    Toast.makeText(this@MainDialerActivity, "Thiết bị đang sử dụng 1 SIM", Toast.LENGTH_SHORT).show()
                }
            }
        }
        UnifiedGlassTokens.attachSpringPress(btnSim)

        val btnCall = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f).apply {
                marginEnd = gap
            }
            background = UnifiedGlassTokens.luminousActionButton(
                palette.accentEmerald, palette.accentEmeraldDeep, d, radiusDp = 20f
            )
            elevation = dpf(6f)
            addView(vecIcon(R.drawable.ic_phone_filled, 18f, Color.WHITE).apply {
                (layoutParams as LinearLayout.LayoutParams).marginEnd = dp(7f)
            })
            addView(TextView(this@MainDialerActivity).apply {
                text = "Gọi"
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f)
                typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                setTextColor(Color.WHITE)
            })
            setOnClickListener {
                triggerHaptic()
                if (dialedDigits.isEmpty()) {
                    val lastNum = repo.loadRecentCalls(1).firstOrNull()?.number
                    if (!lastNum.isNullOrEmpty()) {
                        dialedDigits.append(lastNum)
                        refreshDialDisplay()
                    }
                } else {
                    repo.placeCall(dialedDigits.toString(), prefs.preferredSimSlot)
                }
            }
        }
        UnifiedGlassTokens.attachSpringPress(btnCall)

        val btnBackspace = LinearLayout(this).apply {
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f)
            background = UnifiedGlassTokens.glassCard(palette, d, radiusDp = 18f)
            addView(vecIcon(R.drawable.ic_backspace, 21f, palette.textPrimary))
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
        UnifiedGlassTokens.attachSpringPress(btnBackspace)

        actionRow.addView(btnSim)
        actionRow.addView(btnCall)
        actionRow.addView(btnBackspace)
        container.addView(actionRow)

        refreshDialDisplay()
        return container
    }

    private fun getClipboardPhoneNumber(): String? = try {
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        val txt = cm?.primaryClip?.getItemAt(0)?.text?.toString()?.trim() ?: return null
        val digits = txt.filter { it.isDigit() || it == '+' }
        if (digits.length in 8..15) digits else null
    } catch (_: Throwable) {
        null
    }

    // =========================================================================
    // TAB 2: SMART CALL LOG WITH LIQUID GLASS BOTTOM SHEET ACTIONS
    // =========================================================================
    private fun buildRecentCallsScreen(): View {
        val d = resources.displayMetrics.density
        val wrapper = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16f), dp(2f), dp(16f), 0)
        }

        wrapper.addView(TextView(this).apply {
            text = "Điện thoại"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 25f)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(palette.textPrimary)
        })

        val searchBoxRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(13f), dp(2f), dp(13f), dp(2f))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(42f)
            ).apply {
                topMargin = dp(10f)
                bottomMargin = dp(10f)
            }
            background = UnifiedGlassTokens.glassCard(palette, d, radiusDp = 16f)
        }
        searchBoxRow.addView(vecIcon(R.drawable.ic_search, 16f, palette.textMuted).apply {
            (layoutParams as LinearLayout.LayoutParams).marginEnd = dp(9f)
        })
        val searchEdit = EditText(this).apply {
            hint = "Tìm kiếm số, danh bạ..."
            setText(recentSearchQuery)
            setHintTextColor(palette.textMuted)
            setTextColor(palette.textPrimary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
            background = null
            setSingleLine(true)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f)
        }
        searchBoxRow.addView(searchEdit)
        wrapper.addView(searchBoxRow)

        val filterRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(36f)
            ).apply { bottomMargin = dp(10f) }
        }

        val listScroll = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
            isVerticalScrollBarEnabled = false
        }
        val listContent = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, 0, 0, dp(8f))
        }
        listScroll.addView(listContent)

        val allCalls = repo.loadRecentCalls(120)
        val filterNames = listOf("Tất cả", "Nhỡ", "Đã chặn")
        val filterBtns = mutableListOf<TextView>()

        fun populateRows() {
            listContent.removeAllViews()
            val q = VietnameseT9Matcher.stripVietnameseAccents(recentSearchQuery.trim())
            val filtered = allCalls.filter { item ->
                val passesTab = when (recentFilterIndex) {
                    1 -> item.callType == CallLog.Calls.MISSED_TYPE
                    2 -> item.callType == CallLog.Calls.BLOCKED_TYPE ||
                        item.assessment.trustLevel == CallerTrustLevel.SCAM_BLOCKED ||
                        item.assessment.trustLevel == CallerTrustLevel.SUSPICIOUS_ANNOY
                    else -> true
                }
                val passesQuery = if (q.isEmpty()) true else {
                    val nameClean = VietnameseT9Matcher.stripVietnameseAccents(item.cachedName ?: "")
                    nameClean.contains(q) || item.assessment.normalizedNumber.contains(q)
                }
                passesTab && passesQuery
            }

            if (filtered.isEmpty()) {
                listContent.addView(TextView(this).apply {
                    text = "Chưa có cuộc gọi nào trong mục này."
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
                    setTextColor(palette.textSecondary)
                    gravity = Gravity.CENTER
                    setPadding(0, dp(48f), 0, 0)
                })
                return
            }

            val grouped = CallLogGrouper.groupConsecutive(filtered, enabled = prefs.groupConsecutiveCalls)
            for (grp in grouped) {
                listContent.addView(buildCallLogCard(grp, d))
            }
        }

        filterNames.forEachIndexed { idx, label ->
            val pill = TextView(this).apply {
                text = label
                gravity = Gravity.CENTER
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f).apply {
                    if (idx < 2) marginEnd = dp(8f)
                }
                setOnClickListener {
                    triggerHaptic()
                    recentFilterIndex = idx
                    filterBtns.forEachIndexed { bIdx, btn ->
                        val active = bIdx == recentFilterIndex
                        btn.background = UnifiedGlassTokens.glassCard(
                            palette, d, radiusDp = 16f,
                            tintColor = if (active) palette.accentCobalt else null,
                            tintStrength = 0.30f
                        )
                        btn.setTextColor(if (active) palette.textPrimary else palette.textSecondary)
                    }
                    populateRows()
                }
            }
            val active = idx == recentFilterIndex
            pill.background = UnifiedGlassTokens.glassCard(
                palette, d, radiusDp = 16f,
                tintColor = if (active) palette.accentCobalt else null,
                tintStrength = 0.30f
            )
            pill.setTextColor(if (active) palette.textPrimary else palette.textSecondary)
            filterBtns.add(pill)
            filterRow.addView(pill)
        }

        searchEdit.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                recentSearchQuery = s?.toString() ?: ""
                populateRows()
            }
        })

        wrapper.addView(filterRow)
        wrapper.addView(listScroll)
        populateRows()
        return wrapper
    }

    private fun buildCallLogCard(group: GroupedRecentCall, d: Float): View {
        val item = group.primary
        val accent = UnifiedGlassTokens.trustAccentColor(item.assessment.trustLevel, palette)
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(13f), dp(11f), dp(13f), dp(11f))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(8f) }
            background = UnifiedGlassTokens.glassCard(palette, d, radiusDp = 16f)
            setOnClickListener {
                triggerHaptic()
                showCallActionsSheet(group)
            }
        }
        UnifiedGlassTokens.attachSpringPress(card)

        val statusIconRes = when (item.assessment.trustLevel) {
            CallerTrustLevel.CONTACT -> R.drawable.ic_nav_contacts
            CallerTrustLevel.VERIFIED_UTILITY -> R.drawable.ic_status_verified
            CallerTrustLevel.SUSPICIOUS_ANNOY -> R.drawable.ic_status_warning
            CallerTrustLevel.SCAM_BLOCKED -> R.drawable.ic_status_blocked
            CallerTrustLevel.NEUTRAL_UNKNOWN -> R.drawable.ic_phone_outline
        }

        val badgeBox = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(dp(38f), dp(38f)).apply { marginEnd = dp(12f) }
            background = UnifiedGlassTokens.glassCard(palette, d, radiusDp = 19f, tintColor = accent, tintStrength = 0.42f)
            addView(
                vecIcon(statusIconRes, 18f, Color.WHITE),
                FrameLayout.LayoutParams(dp(18f), dp(18f), Gravity.CENTER)
            )
        }

        val textCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }

        val baseTitle = item.cachedName ?: item.assessment.displayNumber
        val displayTitle = if (group.count > 1) "$baseTitle (${group.count})" else baseTitle
        val statusLine = if (item.assessment.trustLevel == CallerTrustLevel.CONTACT) {
            "Danh bạ · ${item.assessment.carrierName}"
        } else {
            item.assessment.categoryLabel
        }
        val statusColor = if (item.callType == CallLog.Calls.MISSED_TYPE &&
            item.assessment.trustLevel == CallerTrustLevel.CONTACT
        ) palette.accentCoral else accent

        textCol.addView(TextView(this).apply {
            text = displayTitle
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(if (item.callType == CallLog.Calls.MISSED_TYPE) palette.accentCoral else palette.textPrimary)
            maxLines = 1
        })
        textCol.addView(TextView(this).apply {
            text = statusLine
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setTextColor(statusColor)
            maxLines = 1
        })
        val relTime = DateUtils.getRelativeTimeSpanString(
            item.timestampMs,
            System.currentTimeMillis(),
            DateUtils.MINUTE_IN_MILLIS
        )
        textCol.addView(TextView(this).apply {
            text = "$relTime · ${item.simSlotLabel}"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            setTextColor(palette.textMuted)
        })

        val callBtn = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(dp(36f), dp(36f))
            background = UnifiedGlassTokens.glassCard(palette, d, radiusDp = 18f)
            addView(
                vecIcon(R.drawable.ic_phone_outline, 16f, palette.textPrimary),
                FrameLayout.LayoutParams(dp(16f), dp(16f), Gravity.CENTER)
            )
            setOnClickListener {
                triggerHaptic()
                repo.placeCall(item.number, prefs.preferredSimSlot)
            }
        }
        UnifiedGlassTokens.attachSpringPress(callBtn)

        card.addView(badgeBox)
        card.addView(textCol)
        card.addView(callBtn)
        return card
    }

    private fun showCallActionsSheet(group: GroupedRecentCall) {
        val item = group.primary
        val norm = item.assessment.normalizedNumber
        val savedNote = if (norm.isNotEmpty()) prefs.getCallNote(norm) else ""
        val subtitle = buildString {
            append(item.assessment.displayNumber)
            append(" · ")
            append(item.assessment.carrierName)
            if (group.count > 1) append(" · ${group.count} cuộc gọi liên tiếp")
            if (savedNote.isNotEmpty()) {
                append('\n')
                append("Ghi chú: $savedNote")
            }
        }

        LiquidGlassBottomSheet.showActions(
            context = this,
            palette = palette,
            title = item.cachedName ?: item.assessment.displayNumber,
            subtitle = subtitle,
            actions = listOf(
                LiquidGlassBottomSheet.ActionRow(
                    iconRes = R.drawable.ic_phone_filled,
                    title = "Gọi lại ngay",
                    accentColor = palette.accentEmerald
                ) { repo.placeCall(item.number, prefs.preferredSimSlot) },
                LiquidGlassBottomSheet.ActionRow(
                    iconRes = R.drawable.ic_zalo_chat,
                    title = "Mở Zalo 1 chạm",
                    accentColor = palette.accentCobalt
                ) { ZaloLauncher.openZaloChat(this, item.number) },
                LiquidGlassBottomSheet.ActionRow(
                    iconRes = R.drawable.ic_sms_quick,
                    title = "Nhắn tin SMS nhanh"
                ) { ZaloLauncher.openSmsComposer(this, item.number) },
                LiquidGlassBottomSheet.ActionRow(
                    iconRes = R.drawable.ic_tag_label,
                    title = "Gắn nhãn phân loại (Spam / Shipper / An toàn)",
                    accentColor = palette.accentAmber
                ) {
                    startActivity(Intent(this, PostCallTagActivity::class.java).apply {
                        putExtra("raw_number", item.number)
                    })
                },
                LiquidGlassBottomSheet.ActionRow(
                    iconRes = R.drawable.ic_status_blocked,
                    title = "Chặn số này vĩnh viễn",
                    accentColor = palette.accentCoral
                ) {
                    if (norm.isNotEmpty()) {
                        prefs.saveUserTag(norm, "Đã chặn thủ công", CallerTrustLevel.SCAM_BLOCKED)
                        if (prefs.autoSyncSystemBlocked) SystemBlockedNumberSync.pushNumberToSystem(this, norm)
                        Toast.makeText(this, "Đã chặn ${item.assessment.displayNumber}", Toast.LENGTH_SHORT).show()
                        renderCurrentTab()
                    }
                },
                LiquidGlassBottomSheet.ActionRow(
                    iconRes = R.drawable.ic_globe_lookup,
                    title = "Tra cứu thông tin số trên Web"
                ) {
                    val query = Uri.encode("${item.assessment.displayNumber} là số gì lừa đảo")
                    startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/search?q=$query")))
                }
            )
        )
    }

    // =========================================================================
    // TAB 3: CONTACTS
    // =========================================================================
    private fun buildContactsScreen(): View {
        val d = resources.displayMetrics.density
        val wrapper = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16f), dp(2f), dp(16f), 0)
        }

        wrapper.addView(TextView(this).apply {
            text = "Danh bạ"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 25f)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(palette.textPrimary)
        })

        val searchRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(13f), dp(2f), dp(13f), dp(2f))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(42f)
            ).apply {
                topMargin = dp(10f)
                bottomMargin = dp(10f)
            }
            background = UnifiedGlassTokens.glassCard(palette, d, radiusDp = 16f)
        }
        searchRow.addView(vecIcon(R.drawable.ic_search, 16f, palette.textMuted).apply {
            (layoutParams as LinearLayout.LayoutParams).marginEnd = dp(9f)
        })
        val searchBox = EditText(this).apply {
            hint = "Tìm tên hoặc số điện thoại..."
            setHintTextColor(palette.textMuted)
            setTextColor(palette.textPrimary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
            background = null
            setSingleLine(true)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f)
        }
        searchRow.addView(searchBox)
        wrapper.addView(searchRow)

        val scroll = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
            isVerticalScrollBarEnabled = false
        }
        val listLayout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, 0, 0, dp(8f))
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
                listLayout.addView(TextView(this).apply {
                    text = "Không tìm thấy liên hệ phù hợp."
                    setTextColor(palette.textSecondary)
                    gravity = Gravity.CENTER
                    setPadding(0, dp(40f), 0, 0)
                })
                return
            }
            for (c in filtered) {
                val row = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(dp(13f), dp(10f), dp(13f), dp(10f))
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply { bottomMargin = dp(8f) }
                    background = UnifiedGlassTokens.glassCard(palette, d, radiusDp = 16f)
                    setOnClickListener {
                        triggerHaptic()
                        repo.placeCall(c.normalizedNumber, prefs.preferredSimSlot)
                    }
                    setOnLongClickListener {
                        triggerHaptic()
                        showContactActionsSheet(c)
                        true
                    }
                }
                UnifiedGlassTokens.attachSpringPress(row)

                val avatarAccent = if (c.isStarred) palette.accentAmber else palette.accentCobalt
                val avatar = TextView(this).apply {
                    text = c.name.firstOrNull()?.uppercase() ?: "?"
                    gravity = Gravity.CENTER
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
                    setTextColor(Color.WHITE)
                    typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                    layoutParams = LinearLayout.LayoutParams(dp(38f), dp(38f)).apply { marginEnd = dp(12f) }
                    background = UnifiedGlassTokens.glassCard(palette, d, radiusDp = 19f, tintColor = avatarAccent, tintStrength = 0.45f)
                }

                val col = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                }
                val nameRow = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                }
                if (c.isStarred) {
                    nameRow.addView(vecIcon(R.drawable.ic_star_filled, 13f, palette.accentAmber).apply {
                        (layoutParams as LinearLayout.LayoutParams).marginEnd = dp(5f)
                    })
                }
                nameRow.addView(TextView(this).apply {
                    text = c.name
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
                    typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                    setTextColor(palette.textPrimary)
                    maxLines = 1
                })
                col.addView(nameRow)
                col.addView(TextView(this).apply {
                    text = c.phoneNumber
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                    setTextColor(palette.textSecondary)
                })

                val callBtn = FrameLayout(this).apply {
                    layoutParams = LinearLayout.LayoutParams(dp(36f), dp(36f))
                    background = UnifiedGlassTokens.glassCard(palette, d, radiusDp = 18f)
                    addView(
                        vecIcon(R.drawable.ic_phone_outline, 16f, palette.textPrimary),
                        FrameLayout.LayoutParams(dp(16f), dp(16f), Gravity.CENTER)
                    )
                }

                row.addView(avatar)
                row.addView(col)
                row.addView(callBtn)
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
    // TAB 4: STREAMLINED "KHIÊN & CỬ CHỈ" MATCHING 049a6070.jpeg + ACCORDIONS
    // =========================================================================
    private fun buildShieldAndGesturesScreen(): View {
        val d = resources.displayMetrics.density
        val scroll = ScrollView(this).apply {
            setPadding(dp(16f), dp(2f), dp(16f), dp(8f))
            isVerticalScrollBarEnabled = false
        }
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }

        // Top Header + Compact 3D Cobalt Glass Shield Hero matching 049a6070.jpeg!
        val heroRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(2f), 0, dp(12f))
        }
        val titleStack = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        titleStack.addView(TextView(this).apply {
            text = "Khiên & Cử chỉ"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 25f)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(palette.textPrimary)
        })
        titleStack.addView(LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(10f), dp(4f), dp(10f), dp(4f))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(5f) }
            background = UnifiedGlassTokens.glassCard(palette, d, radiusDp = 12f)
            addView(vecIcon(R.drawable.ic_shield_filled, 12f, palette.accentCobalt).apply {
                (layoutParams as LinearLayout.LayoutParams).marginEnd = dp(5f)
            })
            addView(TextView(this@MainDialerActivity).apply {
                text = "Bảo vệ cuộc gọi thông minh"
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
                setTextColor(palette.textSecondary)
            })
        })
        heroRow.addView(titleStack)
        heroRow.addView(ImageView(this).apply {
            setImageResource(R.drawable.img_shield_hero_3d)
            scaleType = ImageView.ScaleType.FIT_CENTER
            layoutParams = LinearLayout.LayoutParams(dp(56f), dp(56f))
        })
        col.addView(heroRow)

        // Core 5 Instant Toggle Cards visible right on screen 1 (Exact match to 049a6070.jpeg!)
        col.addView(buildGlassToggleCard(
            iconRes = R.drawable.ic_nav_shield,
            title = "Chặn spam & lừa đảo tự động",
            subtitle = "Tự động phát hiện và từ chối cuộc gọi rác (<10ms)",
            checked = prefs.shieldEnabled
        ) { prefs.shieldEnabled = it; updateDynamicCapsuleStatus() })

        col.addView(buildGlassToggleCard(
            iconRes = R.drawable.ic_gesture_flip,
            title = "Lật úp tắt tiếng chuông",
            subtitle = "Tắt tiếng cuộc gọi đến khi úp điện thoại xuống",
            checked = prefs.gestureFlipToSilence
        ) { prefs.gestureFlipToSilence = it })

        col.addView(buildGlassToggleCard(
            iconRes = R.drawable.ic_gesture_ear,
            title = "Đưa lên tai tự động bắt máy",
            subtitle = "Tự động nhận cuộc gọi khi đưa máy lên tai",
            checked = prefs.gestureRaiseToAnswer
        ) { prefs.gestureRaiseToAnswer = it })

        col.addView(buildGlassToggleCard(
            iconRes = R.drawable.ic_gesture_pickup,
            title = "Cầm lên giảm âm lượng chuông",
            subtitle = "Giảm âm lượng chuông ngay khi nhấc máy khỏi bàn",
            checked = prefs.gesturePickupReduceRing
        ) { prefs.gesturePickupReduceRing = it })

        col.addView(buildGlassToggleCard(
            iconRes = R.drawable.ic_call_auto_speaker,
            title = "Tự động loa ngoài khi đặt bàn",
            subtitle = "Chuyển sang loa ngoài khi đặt máy phẳng",
            checked = prefs.gestureSmartSpeakerFlat
        ) { prefs.gestureSmartSpeakerFlat = it })

        // Collapsible Accordion 1: Shield Profile, International Wangiri, Emergency Bypass & Custom Prefixes
        col.addView(buildAccordionCard(
            key = "shield_advanced",
            iconRes = R.drawable.ic_status_blocked,
            title = "Hồ sơ Khiên & Bộ lọc nâng cao",
            badgeText = prefs.shieldProfile.title,
            badgeColor = palette.accentCobalt
        ) { content ->
            val profileCards = mutableListOf<LinearLayout>()
            ShieldProfile.entries.forEach { prof ->
                val card = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(dp(12f), dp(10f), dp(12f), dp(10f))
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply { bottomMargin = dp(8f) }
                    setOnClickListener {
                        triggerHaptic()
                        prefs.shieldProfile = prof
                        profileCards.forEachIndexed { idx, c ->
                            val active = ShieldProfile.entries[idx] == prefs.shieldProfile
                            c.background = UnifiedGlassTokens.glassCard(
                                palette, d, radiusDp = 14f,
                                tintColor = if (active) palette.accentCobalt else null,
                                tintStrength = 0.28f
                            )
                        }
                    }
                }
                val active = prof == prefs.shieldProfile
                card.background = UnifiedGlassTokens.glassCard(
                    palette, d, radiusDp = 14f,
                    tintColor = if (active) palette.accentCobalt else null,
                    tintStrength = 0.28f
                )
                card.addView(TextView(this).apply {
                    text = prof.title
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                    typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                    setTextColor(palette.textPrimary)
                })
                card.addView(TextView(this).apply {
                    text = prof.subtitle
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
                    setTextColor(palette.textSecondary)
                })
                profileCards.add(card)
                content.addView(card)
            }

            content.addView(buildGlassToggleCard(
                iconRes = R.drawable.ic_globe_lookup,
                title = "Chặn đầu số quốc tế Wangiri",
                subtitle = "Từ chối nháy máy lừa đảo từ nước ngoài",
                checked = prefs.blockInternationalWangiri
            ) { prefs.blockInternationalWangiri = it })

            content.addView(buildGlassToggleCard(
                iconRes = R.drawable.ic_phone_outline,
                title = "Gọi lặp 2 lần vượt rào",
                subtitle = "Cho đổ chuông nếu số lạ gọi lại trong 3 phút",
                checked = prefs.emergencyRepeatBypass
            ) { prefs.emergencyRepeatBypass = it })

            val tvPrefixes = TextView(this).apply {
                text = "Đầu số tự chặn: ${prefs.getBlockedPrefixes().joinToString("  ·  ") { "$it*" }}"
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                setTextColor(palette.textSecondary)
                setPadding(dp(2f), dp(4f), 0, dp(8f))
            }
            val btnAddPrefix = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    dp(40f)
                )
                background = UnifiedGlassTokens.glassCard(palette, d, radiusDp = 14f, tintColor = palette.accentCobalt, tintStrength = 0.18f)
                addView(vecIcon(R.drawable.ic_plus, 15f, palette.accentCobalt).apply {
                    (layoutParams as LinearLayout.LayoutParams).marginEnd = dp(6f)
                })
                addView(TextView(this@MainDialerActivity).apply {
                    text = "Thêm dải đầu số tự chặn"
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                    typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                    setTextColor(palette.accentCobalt)
                })
                setOnClickListener {
                    LiquidGlassBottomSheet.showTextInput(
                        context = this@MainDialerActivity,
                        palette = palette,
                        title = "Thêm dải đầu số tự chặn",
                        subtitle = "Ví dụ nhập 024730 để chặn mọi số bắt đầu bằng 024730*",
                        hint = "Nhập 3–6 chữ số đầu...",
                        numericOnly = true,
                        confirmLabel = "Chặn đầu số"
                    ) { entered ->
                        prefs.addBlockedPrefix(entered)
                        tvPrefixes.text = "Đầu số tự chặn: ${prefs.getBlockedPrefixes().joinToString("  ·  ") { "$it*" }}"
                    }
                }
            }
            val prefixBtnRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    dp(40f)
                )
            }
            btnAddPrefix.layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f).apply {
                marginEnd = dp(8f)
            }
            val btnManagePrefixes = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f)
                background = UnifiedGlassTokens.glassCard(palette, d, radiusDp = 14f, tintColor = palette.accentCoral, tintStrength = 0.14f)
                addView(vecIcon(R.drawable.ic_status_blocked, 14f, palette.accentCoral).apply {
                    (layoutParams as LinearLayout.LayoutParams).marginEnd = dp(6f)
                })
                addView(TextView(this@MainDialerActivity).apply {
                    text = "Xóa đầu số"
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                    typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                    setTextColor(palette.accentCoral)
                })
                setOnClickListener {
                    showRemoveBlockedPrefixSheet {
                        tvPrefixes.text = "Đầu số tự chặn: ${prefs.getBlockedPrefixes().joinToString("  ·  ") { "$it*" }}"
                    }
                }
            }
            prefixBtnRow.addView(btnAddPrefix)
            prefixBtnRow.addView(btnManagePrefixes)
            content.addView(tvPrefixes)
            content.addView(prefixBtnRow)
        })

        // Collapsible Accordion 2: Extra 3 Smart Gestures (#5, #6, #7)
        col.addView(buildAccordionCard(
            key = "extra_gestures",
            iconRes = R.drawable.ic_gesture_shake,
            title = "Cử chỉ mở rộng & Chống chạm nhầm",
            badgeText = "3 tính năng",
            badgeColor = palette.textSecondary
        ) { content ->
            content.addView(buildGlassToggleCard(
                iconRes = R.drawable.ic_gesture_shake,
                title = "Lắc nhẹ cổ tay để từ chối",
                subtitle = "Lắc ngang 2 nhịp để từ chối nhanh khi tay ướt",
                checked = prefs.gestureShakeToDecline
            ) { prefs.gestureShakeToDecline = it })

            content.addView(buildGlassToggleCard(
                iconRes = R.drawable.ic_gesture_pocket,
                title = "Chống chạm nhầm trong túi quần",
                subtitle = "Khóa thao tác trả lời khi cảm biến bị che trong túi",
                checked = prefs.gesturePocketGuard
            ) { prefs.gesturePocketGuard = it })

            content.addView(buildGlassToggleCard(
                iconRes = R.drawable.ic_gesture_hwkey,
                title = "Phím cứng tắt tiếng / từ chối nhanh",
                subtitle = "Giảm âm lượng tắt chuông · Bấm đúp Nguồn từ chối",
                checked = prefs.gestureHardwareKeyQuickSilence
            ) { prefs.gestureHardwareKeyQuickSilence = it })
        })

        // Collapsible Accordion 2B: v2.2 Smart Utilities & Scheduled Shield AI
        col.addView(buildAccordionCard(
            key = "v22_smart_suite",
            iconRes = R.drawable.ic_speed_dial,
            title = "Tiện ích thông minh & Hẹn giờ Khiên",
            badgeText = "v2.2 Mới",
            badgeColor = palette.accentEmerald
        ) { content ->
            content.addView(buildGlassToggleCard(
                iconRes = R.drawable.ic_clock_schedule,
                title = "Hẹn giờ Khiên AI tự động",
                subtitle = "Tự chuyển Tập trung khung ${ShieldScheduleEvaluator.formatWindowLabel(prefs.getScheduleConfig())}",
                checked = prefs.shieldScheduleEnabled
            ) {
                prefs.shieldScheduleEnabled = it
                updateDynamicCapsuleStatus()
            })

            content.addView(buildGlassToggleCard(
                iconRes = R.drawable.ic_clock_schedule,
                title = "Gồm khung giờ nghỉ trưa (12:00–13:30)",
                subtitle = "Tự lọc số lạ buổi trưa, vẫn giữ Gọi lặp 2 lần vượt rào",
                checked = prefs.shieldNoonRestEnabled
            ) {
                prefs.shieldNoonRestEnabled = it
                updateDynamicCapsuleStatus()
            })

            val btnPickSchedule = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    dp(40f)
                ).apply { bottomMargin = dp(10f) }
                background = UnifiedGlassTokens.glassCard(palette, d, radiusDp = 14f, tintColor = palette.accentCobalt, tintStrength = 0.16f)
                addView(vecIcon(R.drawable.ic_clock_schedule, 15f, palette.accentCobalt).apply {
                    (layoutParams as LinearLayout.LayoutParams).marginEnd = dp(6f)
                })
                addView(TextView(this@MainDialerActivity).apply {
                    text = "Đổi khung giờ đêm (${String.format("%02d:%02d – %02d:%02d", prefs.shieldNightStartHour, prefs.shieldNightStartMinute, prefs.shieldNightEndHour, prefs.shieldNightEndMinute)})"
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                    typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                    setTextColor(palette.accentCobalt)
                })
                setOnClickListener { showSchedulePresetsSheet() }
            }
            content.addView(btnPickSchedule)

            content.addView(buildGlassToggleCard(
                iconRes = R.drawable.ic_headset_voice,
                title = "Đọc tên người gọi & cảnh báo spam",
                subtitle = "Đọc giọng tiếng Việt khi có cuộc gọi đến",
                checked = prefs.announceCallerVoice
            ) { prefs.announceCallerVoice = it })

            content.addView(buildGlassToggleCard(
                iconRes = R.drawable.ic_headset_voice,
                title = "Chỉ đọc khi đeo tai nghe / Bluetooth",
                subtitle = "Giữ riêng tư tối đa, chỉ phát qua tai nghe khi lái xe",
                checked = prefs.announceHeadsetOnly
            ) { prefs.announceHeadsetOnly = it })

            content.addView(buildGlassToggleCard(
                iconRes = R.drawable.ic_vibrate_connect,
                title = "Rung phản hồi khi đầu dây bắt máy",
                subtitle = "Rung nhẹ 2 nhịp ngay giây đối phương nhấc máy",
                checked = prefs.vibrateOnCallConnect
            ) { prefs.vibrateOnCallConnect = it })

            content.addView(buildGlassToggleCard(
                iconRes = R.drawable.ic_minimize_pip,
                title = "Viên thuốc kính nổi khi thu nhỏ",
                subtitle = "Hiển thị sóng âm & bộ đếm giờ nổi khi thoát ra app khác",
                checked = prefs.floatingMiniCapsuleEnabled
            ) { prefs.floatingMiniCapsuleEnabled = it })

            content.addView(buildGlassToggleCard(
                iconRes = R.drawable.ic_group_calls,
                title = "Gom nhóm cuộc gọi liên tiếp",
                subtitle = "Gộp các cuộc gọi nối tiếp cùng 1 số thành 1 thẻ gọn",
                checked = prefs.groupConsecutiveCalls
            ) { prefs.groupConsecutiveCalls = it })

            val speedCount = prefs.getAllSpeedDials().size
            val btnSpeedDial = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    dp(42f)
                )
                background = UnifiedGlassTokens.glassCard(palette, d, radiusDp = 14f, tintColor = palette.accentEmerald, tintStrength = 0.18f)
                addView(vecIcon(R.drawable.ic_speed_dial, 15f, palette.accentEmerald).apply {
                    (layoutParams as LinearLayout.LayoutParams).marginEnd = dp(6f)
                })
                addView(TextView(this@MainDialerActivity).apply {
                    text = "Cài đặt Quay số nhanh phím 2–9 ($speedCount/8 phím)"
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                    typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                    setTextColor(palette.accentEmerald)
                })
                setOnClickListener { showSpeedDialManagerSheet() }
            }
            content.addView(btnSpeedDial)
        })

        // Collapsible Accordion 2C: v2.3 Community GitHub Spam DB + Android System Blocklist 2-Way Sync
        val activeDb = CommunitySpamDbManager.getActiveDb(this)
        val blockedCountNow = prefs.getBlockedNumbers().size
        col.addView(buildAccordionCard(
            key = "v23_spam_sync",
            iconRes = R.drawable.ic_database_cloud,
            title = "Kho Spam GitHub & Đồng bộ Chặn máy",
            badgeText = "v2.3 Mới",
            badgeColor = palette.accentCobalt
        ) { content ->
            val tvDbStats = TextView(this).apply {
                text = "Kho đang dùng: v${activeDb.version} · ${activeDb.totalSpamRules} đầu số rác · ${activeDb.verifiedUtilities.size} đơn vị xác minh · $blockedCountNow số đã chặn"
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                setTextColor(palette.textSecondary)
                setPadding(dp(2f), dp(2f), dp(2f), dp(10f))
            }
            content.addView(tvDbStats)

            val tvSyncGithubLabel = TextView(this).apply {
                text = "Đồng bộ kho Spam từ GitHub (spam_db_vn.json)"
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                setTextColor(Color.WHITE)
            }
            val btnSyncGithub = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    dp(42f)
                ).apply { bottomMargin = dp(8f) }
                background = UnifiedGlassTokens.luminousActionButton(palette.accentCobalt, palette.accentCobaltDeep, d, radiusDp = 14f)
                addView(vecIcon(R.drawable.ic_database_cloud, 15f, Color.WHITE).apply {
                    (layoutParams as LinearLayout.LayoutParams).marginEnd = dp(7f)
                })
                addView(tvSyncGithubLabel)
                setOnClickListener {
                    triggerHaptic()
                    tvSyncGithubLabel.text = "Đang tải spam_db_vn.json..."
                    CommunitySpamDbManager.syncFromGitHub(this@MainDialerActivity) { res ->
                        res.onSuccess { db ->
                            tvSyncGithubLabel.text = "Đã đồng bộ kho v${db.version} (${db.totalSpamRules} rác / ${db.verifiedUtilities.size} xác minh)"
                            tvDbStats.text = "Kho đang dùng: v${db.version} · ${db.totalSpamRules} đầu số rác · ${db.verifiedUtilities.size} đơn vị xác minh · ${prefs.getBlockedNumbers().size} số đã chặn"
                            Toast.makeText(this@MainDialerActivity, "Nạp kho Spam GitHub thành công!", Toast.LENGTH_SHORT).show()
                        }.onFailure { err ->
                            tvSyncGithubLabel.text = "Đồng bộ kho Spam từ GitHub (spam_db_vn.json)"
                            Toast.makeText(this@MainDialerActivity, "Không tải được kho GitHub: ${err.message}", Toast.LENGTH_LONG).show()
                        }
                    }
                }
            }
            UnifiedGlassTokens.attachSpringPress(btnSyncGithub)
            content.addView(btnSyncGithub)

            val urlAndFileRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    dp(40f)
                ).apply { bottomMargin = dp(10f) }
            }
            val btnEditUrl = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f).apply { marginEnd = dp(8f) }
                background = UnifiedGlassTokens.glassCard(palette, d, radiusDp = 14f)
                addView(vecIcon(R.drawable.ic_link_url, 15f, palette.textPrimary).apply {
                    (layoutParams as LinearLayout.LayoutParams).marginEnd = dp(6f)
                })
                addView(TextView(this@MainDialerActivity).apply {
                    text = "Đổi link JSON"
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                    setTextColor(palette.textPrimary)
                })
                setOnClickListener {
                    LiquidGlassBottomSheet.showTextInput(
                        context = this@MainDialerActivity,
                        palette = palette,
                        title = "Link kho Spam JSON (GitHub Raw)",
                        subtitle = "Dán đường dẫn raw tới tệp spam_db_vn.json của riêng bạn",
                        hint = CommunitySpamDbManager.DEFAULT_DB_URL,
                        initialText = prefs.communitySpamDbUrl,
                        confirmLabel = "Lưu link"
                    ) { entered ->
                        if (entered.trim().startsWith("http")) {
                            prefs.communitySpamDbUrl = entered.trim()
                            Toast.makeText(this@MainDialerActivity, "Đã lưu link kho Spam JSON", Toast.LENGTH_SHORT).show()
                        }
                    }
                }
            }
            val btnImportLocalDb = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f)
                background = UnifiedGlassTokens.glassCard(palette, d, radiusDp = 14f)
                addView(vecIcon(R.drawable.ic_backup_json, 15f, palette.textPrimary).apply {
                    rotation = 180f
                    (layoutParams as LinearLayout.LayoutParams).marginEnd = dp(6f)
                })
                addView(TextView(this@MainDialerActivity).apply {
                    text = "Nạp file JSON"
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                    setTextColor(palette.textPrimary)
                })
                setOnClickListener { importCommunityDbLauncher.launch(arrayOf("application/json", "*/*")) }
            }
            urlAndFileRow.addView(btnEditUrl)
            urlAndFileRow.addView(btnImportLocalDb)
            content.addView(urlAndFileRow)

            content.addView(buildGlassToggleCard(
                iconRes = R.drawable.ic_sync_system,
                title = "Tự đồng bộ Danh sách chặn Android",
                subtitle = "Liên kết 2 chiều với kho số chặn gốc của máy ColorOS",
                checked = prefs.autoSyncSystemBlocked
            ) { prefs.autoSyncSystemBlocked = it })

            val sysSyncRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    dp(42f)
                )
            }
            val btnSyncSystemNow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f).apply { marginEnd = dp(8f) }
                background = UnifiedGlassTokens.glassCard(palette, d, radiusDp = 14f, tintColor = palette.accentEmerald, tintStrength = 0.20f)
                addView(vecIcon(R.drawable.ic_sync_system, 15f, palette.accentEmerald).apply {
                    (layoutParams as LinearLayout.LayoutParams).marginEnd = dp(6f)
                })
                addView(TextView(this@MainDialerActivity).apply {
                    text = "Đồng bộ ngay"
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                    typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                    setTextColor(palette.accentEmerald)
                })
                setOnClickListener {
                    triggerHaptic()
                    val report = SystemBlockedNumberSync.syncTwoWay(this@MainDialerActivity)
                    Toast.makeText(this@MainDialerActivity, report.message, Toast.LENGTH_LONG).show()
                    renderCurrentTab()
                }
            }
            val btnManageBlocked = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f)
                background = UnifiedGlassTokens.glassCard(palette, d, radiusDp = 14f, tintColor = palette.accentCoral, tintStrength = 0.16f)
                addView(vecIcon(R.drawable.ic_list_block, 15f, palette.accentCoral).apply {
                    (layoutParams as LinearLayout.LayoutParams).marginEnd = dp(6f)
                })
                addView(TextView(this@MainDialerActivity).apply {
                    text = "Số đã chặn ($blockedCountNow)"
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                    typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                    setTextColor(palette.accentCoral)
                })
                setOnClickListener { showBlockedNumbersManagerSheet() }
            }
            sysSyncRow.addView(btnSyncSystemNow)
            sysSyncRow.addView(btnManageBlocked)
            content.addView(sysSyncRow)
        })

        // Collapsible Accordion 3: ColorOS 17 4-Permission Guard
        val (permGrantedCount, permCardView) = buildColorOsPermissionGuardCard(d)
        col.addView(buildAccordionCard(
            key = "coloros_perms",
            iconRes = R.drawable.ic_check_circle,
            title = "Quyền hệ thống ColorOS 17",
            badgeText = "$permGrantedCount/4 đã cấp",
            badgeColor = if (permGrantedCount == 4) palette.accentEmerald else palette.accentAmber
        ) { content ->
            content.addView(permCardView)
        })

        // Collapsible Accordion 4: Glass Studio, LiquidGlassSlider, JSON Backup & GitHub Updater
        col.addView(buildAccordionCard(
            key = "glass_studio",
            iconRes = R.drawable.ic_sliders,
            title = "Chất liệu Kính, Sao lưu & Cập nhật",
            badgeText = prefs.glassThemeMode.label,
            badgeColor = palette.accentCobalt
        ) { content ->
            content.addView(buildAppearanceAndBackupCard(d))
        })

        scroll.addView(col)
        return scroll
    }

    private fun buildAccordionCard(
        key: String,
        iconRes: Int,
        title: String,
        badgeText: String,
        badgeColor: Int,
        populateBody: (LinearLayout) -> Unit
    ): View {
        val d = resources.displayMetrics.density
        val expanded = expandedAccordions.contains(key)

        val outer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(8f) }
            background = UnifiedGlassTokens.glassCard(palette, d, radiusDp = 16f)
        }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(13f), dp(12f), dp(13f), dp(12f))
        }
        val iconWrap = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(dp(32f), dp(32f)).apply { marginEnd = dp(11f) }
            background = UnifiedGlassTokens.glassCard(palette, d, radiusDp = 11f, tintColor = badgeColor, tintStrength = 0.22f)
            addView(
                vecIcon(iconRes, 16f, palette.textPrimary),
                FrameLayout.LayoutParams(dp(16f), dp(16f), Gravity.CENTER)
            )
        }
        val tvTitle = TextView(this).apply {
            text = title
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.8f)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(palette.textPrimary)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val tvBadge = TextView(this).apply {
            text = badgeText
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(badgeColor)
            setPadding(0, 0, dp(6f), 0)
        }
        val chevron = vecIcon(R.drawable.ic_chevron_down, 16f, palette.textMuted).apply {
            rotation = if (expanded) 180f else 0f
        }
        header.addView(iconWrap)
        header.addView(tvTitle)
        header.addView(tvBadge)
        header.addView(chevron)

        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12f), 0, dp(12f), dp(12f))
            visibility = if (expanded) View.VISIBLE else View.GONE
        }
        populateBody(body)

        header.setOnClickListener {
            triggerHaptic()
            val nowOpen = body.visibility != View.VISIBLE
            if (nowOpen) expandedAccordions.add(key) else expandedAccordions.remove(key)
            body.visibility = if (nowOpen) View.VISIBLE else View.GONE
            chevron.animate().rotation(if (nowOpen) 180f else 0f).setDuration(160L).start()
        }

        outer.addView(header)
        outer.addView(body)
        return outer
    }

    private fun buildGlassToggleCard(
        iconRes: Int,
        title: String,
        subtitle: String,
        checked: Boolean,
        onChanged: (Boolean) -> Unit
    ): View {
        val d = resources.displayMetrics.density
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(13f), dp(11f), dp(13f), dp(11f))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(8f) }
            background = UnifiedGlassTokens.glassCard(palette, d, radiusDp = 16f)
        }

        val iconWrap = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(dp(34f), dp(34f)).apply { marginEnd = dp(11f) }
            background = UnifiedGlassTokens.glassCard(palette, d, radiusDp = 11f, tintColor = palette.accentCobalt, tintStrength = 0.22f)
            addView(
                vecIcon(iconRes, 17f, palette.textPrimary),
                FrameLayout.LayoutParams(dp(17f), dp(17f), Gravity.CENTER)
            )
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
            setPadding(0, dp(2f), 0, 0)
        })

        val sw = LiquidGlassSwitch(this).apply {
            setCheckedImmediate(checked)
            onCheckedChanged = { next ->
                triggerHaptic()
                onChanged(next)
            }
        }

        row.addView(iconWrap)
        row.addView(textCol)
        row.addView(sw)
        return row
    }

    private fun buildColorOsPermissionGuardCard(d: Float): Pair<Int, View> {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(4f), dp(2f), dp(4f), dp(2f))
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
            Triple("Trình gọi điện mặc định", isDialerHeld) { requestRole(RoleManager.ROLE_DIALER) },
            Triple("Dịch vụ lọc cuộc gọi rác", isScreeningHeld) { requestRole(RoleManager.ROLE_CALL_SCREENING) },
            Triple("Hiển thị trên màn hình khóa", canOverlay) {
                startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
            },
            Triple("Chạy nền không tối ưu pin", ignoringBattery) {
                startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName")))
            }
        )
        val granted = checks.count { it.second }

        checks.forEachIndexed { idx, (label, ok, fixAction) ->
            val line = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, dp(8f), 0, dp(8f))
                setOnClickListener { if (!ok) fixAction() }
            }
            line.addView(TextView(this).apply {
                text = label
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                setTextColor(palette.textPrimary)
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            })
            line.addView(TextView(this).apply {
                text = if (ok) "Đã cấp" else "Cấp quyền ›"
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                setTextColor(if (ok) palette.accentEmerald else palette.accentAmber)
            })
            card.addView(line)
            if (idx < checks.lastIndex) {
                card.addView(View(this).apply {
                    layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 1)
                    setBackgroundColor(palette.bottomRimSoft)
                })
            }
        }
        return granted to card
    }

    private fun buildAppearanceAndBackupCard(d: Float): View {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(2f), dp(2f), dp(2f), dp(2f))
        }

        val modeRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(36f)
            ).apply { bottomMargin = dp(12f) }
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
                background = UnifiedGlassTokens.glassCard(
                    palette, d, radiusDp = 13f,
                    tintColor = if (active) palette.accentCobalt else null,
                    tintStrength = 0.32f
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

        val tvOpacity = TextView(this).apply {
            text = "Độ mờ nền kính: ${prefs.glassOpacityPct}%"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            setTextColor(palette.textPrimary)
        }
        val sliderOpacity = LiquidGlassSlider(
            context = this,
            palette = palette,
            minValue = 20,
            maxValue = 95,
            initialValue = prefs.glassOpacityPct,
            onProgressChanged = { v ->
                prefs.glassOpacityPct = v
                tvOpacity.text = "Độ mờ nền kính: $v%"
            },
            onTrackingStopped = { rebuildShell() }
        )
        card.addView(tvOpacity)
        card.addView(sliderOpacity)

        val tvBlur = TextView(this).apply {
            text = "Độ bóng & tán xạ kính: ${prefs.glassBlurRadius}px"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            setTextColor(palette.textPrimary)
            setPadding(0, dp(6f), 0, 0)
        }
        val sliderBlur = LiquidGlassSlider(
            context = this,
            palette = palette,
            minValue = 0,
            maxValue = 80,
            initialValue = prefs.glassBlurRadius,
            onProgressChanged = { v ->
                prefs.glassBlurRadius = v
                tvBlur.text = "Độ bóng & tán xạ kính: ${v}px"
            },
            onTrackingStopped = { rebuildShell() }
        )
        card.addView(tvBlur)
        card.addView(sliderBlur)

        val backupRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(42f)
            ).apply { topMargin = dp(10f) }
        }
        val btnExport = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f).apply { marginEnd = dp(8f) }
            background = UnifiedGlassTokens.glassCard(palette, d, radiusDp = 14f)
            addView(vecIcon(R.drawable.ic_backup_json, 15f, palette.textPrimary).apply {
                (layoutParams as LinearLayout.LayoutParams).marginEnd = dp(6f)
            })
            addView(TextView(this@MainDialerActivity).apply {
                text = "Xuất JSON"
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                setTextColor(palette.textPrimary)
            })
            setOnClickListener { exportBackupLauncher.launch("coloros17_dialer_backup.json") }
        }
        val btnImport = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f)
            background = UnifiedGlassTokens.glassCard(palette, d, radiusDp = 14f)
            addView(vecIcon(R.drawable.ic_backup_json, 15f, palette.textPrimary).apply {
                rotation = 180f
                (layoutParams as LinearLayout.LayoutParams).marginEnd = dp(6f)
            })
            addView(TextView(this@MainDialerActivity).apply {
                text = "Khôi phục"
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                setTextColor(palette.textPrimary)
            })
            setOnClickListener { importBackupLauncher.launch(arrayOf("application/json", "*/*")) }
        }
        backupRow.addView(btnExport)
        backupRow.addView(btnImport)
        card.addView(backupRow)

        val tvUpdate = TextView(this).apply {
            text = "Kiểm tra cập nhật APK (v2.3)"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(palette.accentCobalt)
        }
        val btnUpdate = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(42f)
            ).apply { topMargin = dp(8f) }
            background = UnifiedGlassTokens.glassCard(palette, d, radiusDp = 14f, tintColor = palette.accentCobalt, tintStrength = 0.16f)
            addView(vecIcon(R.drawable.ic_update_cloud, 15f, palette.accentCobalt).apply {
                (layoutParams as LinearLayout.LayoutParams).marginEnd = dp(7f)
            })
            addView(tvUpdate)
            setOnClickListener {
                tvUpdate.text = "Đang kiểm tra bản phát hành..."
                InAppUpdateManager.checkLatestRelease { res ->
                    res.onSuccess { rel ->
                        val pkgInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            packageManager.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(0))
                        } else {
                            @Suppress("DEPRECATION")
                            packageManager.getPackageInfo(packageName, 0)
                        }
                        val curCode = pkgInfo.longVersionCode.toInt()
                        if (rel.versionCode > curCode && rel.apkDownloadUrl.isNotEmpty()) {
                            tvUpdate.text = "Đang tải ${rel.tagName}..."
                            InAppUpdateManager.downloadAndPromptInstall(this@MainDialerActivity, rel.apkDownloadUrl) { _, msg ->
                                Toast.makeText(this@MainDialerActivity, msg, Toast.LENGTH_LONG).show()
                            }
                        } else {
                            tvUpdate.text = "Đang dùng bản mới nhất (${rel.tagName})"
                        }
                    }.onFailure {
                        tvUpdate.text = "Kiểm tra cập nhật APK (v2.3)"
                        Toast.makeText(this@MainDialerActivity, "Chưa có bản Release mới trên GitHub.", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }
        card.addView(btnUpdate)
        return card
    }

    private fun showContactActionsSheet(contact: ContactItem) {
        LiquidGlassBottomSheet.showActions(
            context = this,
            palette = palette,
            title = contact.name,
            subtitle = contact.phoneNumber,
            actions = listOf(
                LiquidGlassBottomSheet.ActionRow(
                    iconRes = R.drawable.ic_phone_filled,
                    title = "Gọi ngay",
                    accentColor = palette.accentEmerald
                ) { repo.placeCall(contact.normalizedNumber, prefs.preferredSimSlot) },
                LiquidGlassBottomSheet.ActionRow(
                    iconRes = R.drawable.ic_zalo_chat,
                    title = "Mở Zalo 1 chạm",
                    accentColor = palette.accentCobalt
                ) { ZaloLauncher.openZaloChat(this, contact.normalizedNumber) },
                LiquidGlassBottomSheet.ActionRow(
                    iconRes = R.drawable.ic_sms_quick,
                    title = "Nhắn tin SMS"
                ) { ZaloLauncher.openSmsComposer(this, contact.normalizedNumber) },
                LiquidGlassBottomSheet.ActionRow(
                    iconRes = R.drawable.ic_speed_dial,
                    title = "Gán vào phím Quay số nhanh (2–9)",
                    accentColor = palette.accentAmber
                ) { showPickDigitForContactSheet(contact) }
            )
        )
    }

    private fun showPickDigitForContactSheet(contact: ContactItem) {
        val rows = (2..9).map { digit ->
            val cur = prefs.getSpeedDial(digit)
            val label = if (cur != null) "Phím $digit (Đang gắn: ${cur.name})" else "Phím $digit (Trống)"
            LiquidGlassBottomSheet.ActionRow(
                iconRes = R.drawable.ic_speed_dial,
                title = label,
                accentColor = if (cur == null) palette.accentEmerald else palette.textSecondary
            ) {
                prefs.setSpeedDial(digit, contact.name, contact.normalizedNumber)
                Toast.makeText(this, "Đã gắn ${contact.name} vào phím $digit", Toast.LENGTH_SHORT).show()
                if (currentTab == 0) renderCurrentTab()
            }
        }
        LiquidGlassBottomSheet.showActions(
            context = this,
            palette = palette,
            title = "Gán quay số nhanh cho ${contact.name}",
            subtitle = "Nhấn giữ phím số tương ứng trên Bàn phím để gọi 1 chạm",
            actions = rows
        )
    }

    private fun showSpeedDialManagerSheet() {
        val rows = (2..9).map { digit ->
            val entry = prefs.getSpeedDial(digit)
            LiquidGlassBottomSheet.ActionRow(
                iconRes = R.drawable.ic_speed_dial,
                title = if (entry != null) "Phím $digit · ${entry.name} (${entry.normalizedNumber})" else "Phím $digit · Chạm để gắn số",
                accentColor = if (entry != null) palette.accentCobalt else null
            ) {
                showAssignSpeedDialSheet(digit)
            }
        }
        LiquidGlassBottomSheet.showActions(
            context = this,
            palette = palette,
            title = "Quay số nhanh phím 2–9",
            subtitle = "Nhấn giữ phím 2–9 trên bàn phím quay số để gọi tức thì",
            actions = rows
        )
    }

    private fun showAssignSpeedDialSheet(digit: Int) {
        val existing = prefs.getSpeedDial(digit)
        val actions = mutableListOf<LiquidGlassBottomSheet.ActionRow>()
        val topContacts = cachedContacts.take(6)
        for (c in topContacts) {
            actions.add(
                LiquidGlassBottomSheet.ActionRow(
                    iconRes = R.drawable.ic_nav_contacts,
                    title = "${c.name} · ${c.phoneNumber}",
                    accentColor = if (c.isStarred) palette.accentAmber else palette.accentCobalt
                ) {
                    prefs.setSpeedDial(digit, c.name, c.normalizedNumber)
                    Toast.makeText(this, "Đã gắn ${c.name} vào phím $digit", Toast.LENGTH_SHORT).show()
                    renderCurrentTab()
                }
            )
        }
        actions.add(
            LiquidGlassBottomSheet.ActionRow(
                iconRes = R.drawable.ic_plus,
                title = "Nhập số điện thoại thủ công...",
                accentColor = palette.accentEmerald
            ) {
                LiquidGlassBottomSheet.showTextInput(
                    context = this,
                    palette = palette,
                    title = "Nhập số cho phím $digit",
                    subtitle = "Nhấn giữ phím $digit trên bàn phím để gọi nhanh số này",
                    hint = "Ví dụ: 0987654321",
                    initialText = existing?.normalizedNumber ?: "",
                    numericOnly = true,
                    confirmLabel = "Gắn phím $digit"
                ) { raw ->
                    val norm = VietnamesePhoneClassifier.normalizeNumber(raw)
                    if (norm.length >= 3) {
                        val name = repo.findContactNameByNumber(norm) ?: VietnamesePhoneClassifier.formatDisplayNumber(norm)
                        prefs.setSpeedDial(digit, name, norm)
                        Toast.makeText(this, "Đã gắn $name vào phím $digit", Toast.LENGTH_SHORT).show()
                        renderCurrentTab()
                    }
                }
            }
        )
        if (existing != null) {
            actions.add(
                LiquidGlassBottomSheet.ActionRow(
                    iconRes = R.drawable.ic_status_blocked,
                    title = "Xóa quay số nhanh phím $digit",
                    accentColor = palette.accentCoral
                ) {
                    prefs.clearSpeedDial(digit)
                    Toast.makeText(this, "Đã gỡ phím $digit", Toast.LENGTH_SHORT).show()
                    renderCurrentTab()
                }
            )
        }
        LiquidGlassBottomSheet.showActions(
            context = this,
            palette = palette,
            title = "Gắn Quay số nhanh · Phím $digit",
            subtitle = existing?.let { "Đang gắn: ${it.name} (${it.normalizedNumber})" } ?: "Chọn từ danh bạ hoặc nhập số mới",
            actions = actions
        )
    }

    private fun showSchedulePresetsSheet() {
        val presets = listOf(
            Triple("22:00 – 07:00 (Tiêu chuẩn)", 22 to 0, 7 to 0),
            Triple("23:00 – 06:30 (Ngủ muộn)", 23 to 0, 6 to 30),
            Triple("21:30 – 07:00 (Nghỉ sớm)", 21 to 30, 7 to 0),
            Triple("22:30 – 06:00 (Công sở)", 22 to 30, 6 to 0)
        )
        LiquidGlassBottomSheet.showActions(
            context = this,
            palette = palette,
            title = "Khung giờ Hẹn giờ Khiên AI",
            subtitle = "Tự chuyển sang Tập trung / Đêm (giữ nguyên Gọi lặp 2 lần vượt rào)",
            actions = presets.map { (label, start, end) ->
                LiquidGlassBottomSheet.ActionRow(
                    iconRes = R.drawable.ic_clock_schedule,
                    title = label,
                    accentColor = palette.accentCobalt
                ) {
                    prefs.shieldNightStartHour = start.first
                    prefs.shieldNightStartMinute = start.second
                    prefs.shieldNightEndHour = end.first
                    prefs.shieldNightEndMinute = end.second
                    prefs.shieldScheduleEnabled = true
                    updateDynamicCapsuleStatus()
                    renderCurrentTab()
                }
            }
        )
    }

    private fun showBlockedNumbersManagerSheet() {
        val blocked = prefs.getBlockedNumbers().sorted()
        if (blocked.isEmpty()) {
            LiquidGlassBottomSheet.showActions(
                context = this,
                palette = palette,
                title = "Danh sách số đã chặn",
                subtitle = "Chưa có số nào bị chặn. Bạn có thể bấm 'Đồng bộ ngay' để nhập số đã chặn trên máy.",
                actions = listOf(
                    LiquidGlassBottomSheet.ActionRow(
                        iconRes = R.drawable.ic_sync_system,
                        title = "Đồng bộ từ Danh sách chặn hệ thống",
                        accentColor = palette.accentEmerald
                    ) {
                        val rep = SystemBlockedNumberSync.syncTwoWay(this)
                        Toast.makeText(this, rep.message, Toast.LENGTH_LONG).show()
                        renderCurrentTab()
                    }
                )
            )
            return
        }
        val rows = blocked.take(15).map { num ->
            val formatted = VietnamesePhoneClassifier.formatDisplayNumber(num)
            LiquidGlassBottomSheet.ActionRow(
                iconRes = R.drawable.ic_status_blocked,
                title = "Bỏ chặn · $formatted",
                accentColor = palette.accentCoral
            ) {
                prefs.removeBlockedNumber(num)
                if (prefs.autoSyncSystemBlocked) {
                    SystemBlockedNumberSync.removeNumberFromSystem(this, num)
                }
                Toast.makeText(this, "Đã bỏ chặn $formatted (App & Hệ thống)", Toast.LENGTH_SHORT).show()
                renderCurrentTab()
            }
        }
        LiquidGlassBottomSheet.showActions(
            context = this,
            palette = palette,
            title = "Danh sách số đã chặn (${blocked.size})",
            subtitle = "Chạm vào bất kỳ số nào để bỏ chặn đồng thời trên cả App và Hệ thống",
            actions = rows
        )
    }

    private fun showRemoveBlockedPrefixSheet(onUpdated: () -> Unit) {
        val prefixes = prefs.getBlockedPrefixes().sorted()
        if (prefixes.isEmpty()) {
            Toast.makeText(this, "Chưa có dải đầu số tự chặn nào.", Toast.LENGTH_SHORT).show()
            return
        }
        LiquidGlassBottomSheet.showActions(
            context = this,
            palette = palette,
            title = "Gỡ dải đầu số tự chặn",
            subtitle = "Chạm vào đầu số bất kỳ để gỡ khỏi danh sách chặn",
            actions = prefixes.map { pfx ->
                LiquidGlassBottomSheet.ActionRow(
                    iconRes = R.drawable.ic_status_blocked,
                    title = "Gỡ chặn đầu số $pfx*",
                    accentColor = palette.accentCoral
                ) {
                    prefs.removeBlockedPrefix(pfx)
                    Toast.makeText(this, "Đã gỡ đầu số $pfx*", Toast.LENGTH_SHORT).show()
                    onUpdated()
                }
            }
        )
    }
}
