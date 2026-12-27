package com.example.coloros17dialer.ui

import android.Manifest
import android.annotation.SuppressLint
import android.app.role.RoleManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.RenderEffect
import android.graphics.Shader
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.Bundle
import android.os.PowerManager
import android.provider.CallLog
import android.provider.ContactsContract
import android.provider.Settings
import android.telecom.TelecomManager
import android.text.Editable
import android.text.format.DateUtils
import android.text.TextWatcher
import android.util.TypedValue
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.BackEventCompat
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import android.view.ViewTreeObserver
import androidx.dynamicanimation.animation.DynamicAnimation
import androidx.dynamicanimation.animation.FloatValueHolder
import androidx.dynamicanimation.animation.SpringAnimation
import androidx.dynamicanimation.animation.SpringForce
import kotlin.math.abs
import kotlin.math.roundToInt
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.RecyclerView
import com.example.coloros17dialer.R
import com.example.coloros17dialer.core.audio.LiquidKeyAudioEngine
import com.example.coloros17dialer.core.data.CallLogGrouper
import com.example.coloros17dialer.core.data.ContactMaintenanceEngine
import com.example.coloros17dialer.core.glass.EcosystemGlassBridge
import com.example.coloros17dialer.core.poster.ContactPosterStore
import com.example.coloros17dialer.core.reminder.CallBackReminderScheduler
import com.example.coloros17dialer.core.data.SystemBlockedNumberSync
import com.example.coloros17dialer.core.data.TelecomRepository
import com.example.coloros17dialer.core.model.CallerTrustLevel
import com.example.coloros17dialer.core.model.ContactItem
import com.example.coloros17dialer.core.model.GlassThemeMode
import com.example.coloros17dialer.core.model.GroupedRecentCall
import com.example.coloros17dialer.core.model.RecentCallItem
import com.example.coloros17dialer.core.model.ShieldProfile
import com.example.coloros17dialer.core.model.SwipeActionOption
import com.example.coloros17dialer.core.spam.CommunitySpamDbManager
import com.example.coloros17dialer.core.spam.ShieldScheduleEvaluator
import com.example.coloros17dialer.core.spam.VietnamesePhoneClassifier
import com.example.coloros17dialer.core.record.AutoRecordMode
import com.example.coloros17dialer.core.record.CallRecorder
import com.example.coloros17dialer.core.record.RecordingStore
import com.example.coloros17dialer.core.storage.DialerPrefs
import com.example.coloros17dialer.service.MissedCallNotifier
import com.example.coloros17dialer.core.t9.VietnameseT9Matcher
import com.example.coloros17dialer.core.update.InAppUpdateManager
import com.example.coloros17dialer.core.util.AppIconManager
import com.example.coloros17dialer.core.util.AppShortcutPublisher
import com.example.coloros17dialer.core.util.MultiMessengerLauncher
import com.example.coloros17dialer.core.util.AppIconStyle
import com.example.coloros17dialer.core.util.ContactMerger
import com.example.coloros17dialer.core.util.DialCodes
import com.example.coloros17dialer.core.util.ZaloLauncher
import com.example.coloros17dialer.ui.adapter.CallLogAdapter
import com.example.coloros17dialer.ui.adapter.CallLogSwipeHelper
import com.example.coloros17dialer.ui.adapter.ContactsAdapter
import com.example.coloros17dialer.service.CallSessionBus
import com.example.coloros17dialer.ui.glass.CircleBitmapDrawable
import com.example.coloros17dialer.ui.glass.ShieldRingView
import com.example.coloros17dialer.ui.glass.AlphabetIndexView
import com.example.coloros17dialer.ui.glass.FloatingGlassContextPopup
import com.example.coloros17dialer.ui.glass.FloatingGlassDockView
import com.example.coloros17dialer.widget.SlateGlassDialerWidgetProvider
import com.example.coloros17dialer.ui.glass.LiquidGlassBottomSheet
import com.example.coloros17dialer.ui.glass.LiquidGlassSlider
import com.example.coloros17dialer.ui.glass.LiquidGlassSwitch
import com.example.coloros17dialer.ui.glass.ShieldWeeklyChartView
import com.example.coloros17dialer.ui.glass.UnifiedGlassTokens
import java.util.concurrent.Executors

/**
 * ColorOS 17 · Liquid Glass Dialer & Spam Shield v3.1.0
 * - Unified Call Log Home + 120Hz Spring-Physics Sliding Smoked Glass T9 Keypad Drawer
 * - Floating Liquid Glass Pill Bottom Dock ("viên thuốc" 3 tabs: Cuộc gọi · Danh bạ · Khiên AI)
 *   paired side-by-side with the Circular Dialpad / Collapse Trigger Orb
 * - Real-time GPU RenderEffect blur on background list when keypad slides open (Android 12+)
 */
class MainDialerActivity : AppCompatActivity() {

    companion object {
        const val ACTION_OPEN_KEYPAD = "com.example.coloros17dialer.ACTION_OPEN_KEYPAD"
        const val ACTION_OPEN_MISSED = "com.example.coloros17dialer.ACTION_OPEN_MISSED"
        const val ACTION_OPEN_CONTACTS = "com.example.coloros17dialer.ACTION_OPEN_CONTACTS"
        const val ACTION_OPEN_SHIELD = "com.example.coloros17dialer.ACTION_OPEN_SHIELD"
        const val ACTION_TOGGLE_FOCUS = "com.example.coloros17dialer.ACTION_TOGGLE_FOCUS"
        const val ACTION_AUTO_REDIAL_PROMPT = "com.example.coloros17dialer.ACTION_AUTO_REDIAL_PROMPT"
        const val EXTRA_AUTO_REDIAL_NUMBER = "extra_auto_redial_number"
        private const val STATE_TAB = "state_tab"

        /** Mã nạp thẻ, mã dịch vụ có thể rất dài nên không giới hạn ngắn như số điện thoại. */
        private const val MAX_DIAL_LENGTH = 48

        /** Ký tự được phép quay: dấu "," là nghỉ, dấu ";" là chờ xác nhận rồi mới gửi tiếp. */
        private const val DIALABLE_CHARS = "0123456789+*#,;"
    }

    private lateinit var prefs: DialerPrefs
    private lateinit var repo: TelecomRepository
    private lateinit var palette: UnifiedGlassTokens.Palette

    private lateinit var rootFrame: FrameLayout
    private lateinit var topCapsuleHost: FrameLayout
    private lateinit var dynamicCapsuleView: LinearLayout
    private lateinit var dynamicCapsuleText: TextView
    private lateinit var dynamicCapsuleIcon: ImageView
    private lateinit var pageHost: FrameLayout
    private lateinit var bottomFadeScrim: View

    // Sliding 120Hz Keypad Drawer + Scrim + Morphing Floating Pill Dock
    private lateinit var keypadScrimView: View
    private lateinit var keypadDrawerSheet: LinearLayout
    private lateinit var bottomDockRow: LinearLayout
    private lateinit var floatingDock: FloatingGlassDockView
    private lateinit var dialpadTriggerBtn: FrameLayout
    private lateinit var dialpadTriggerIcon: ImageView
    private var isKeypadOpen = false
    private var dockMorphProgress = 0f
    private var dockMorphAnim: SpringAnimation? = null
    private var blurMorphAnim: SpringAnimation? = null
    private var currentBlurProgress = 0f
    private var lastAppliedBlurStep = -1

    // Persistent 3 Tab Pages (0 = Cuộc gọi, 1 = Danh bạ, 2 = Khiên AI)
    private val tabPages = arrayOfNulls<View>(4)
    private var builtSettingsPage: View? = null
    private var favoritesStrip: LinearLayout? = null
    private var favoritesScroller: View? = null
    private var shieldRing: ShieldRingView? = null
    private var shieldRingTitle: TextView? = null
    private var shieldRingSubtitle: TextView? = null
    private var shieldRingButton: View? = null
    private var recentBlockedList: LinearLayout? = null
    private val thumbCache = HashMap<String, android.graphics.Bitmap>()
    private var currentTab = 0

    // Async Cached Data
    private val ioExecutor = Executors.newSingleThreadExecutor()
    @Volatile
    private var cachedContacts: List<ContactItem> = emptyList()
    @Volatile
    private var cachedRecentCalls: List<RecentCallItem> = emptyList()
    private var lastAutoSyncMs = 0L

    // Live UI bindings
    private val dialedDigits = StringBuilder()
    private var keypadDigitsTv: TextView? = null
    private var keypadMatchPill: LinearLayout? = null
    private var keypadMatchIcon: ImageView? = null
    private var keypadMatchTv: TextView? = null
    private var keypadRefreshFn: (() -> Unit)? = null

    private var recentFilterIndex = 0
    private var recentSearchQuery = ""
    private var callLogAdapter: CallLogAdapter? = null
    private var recentEmptyTv: TextView? = null

    private var contactsSearchQuery = ""
    private var contactsAdapter: ContactsAdapter? = null
    private var contactsEmptyTv: TextView? = null

    // Auto-Redial on Busy Controller (3 retries, 15s interval)
    private val mainUiHandler = Handler(Looper.getMainLooper())
    private var autoRedialBanner: LinearLayout? = null
    private var autoRedialTv: TextView? = null
    private var autoRedialActionBtn: TextView? = null
    private var autoRedialNumber: String? = null
    private var autoRedialRemainingTries = 0
    private var autoRedialCountdownSec = 0
    private var autoRedialActiveLoop = false
    private var autoRedialStartedAtMs = 0L
    private val autoRedialTicker = object : Runnable {
        override fun run() {
            if (!autoRedialActiveLoop || autoRedialNumber.isNullOrEmpty()) return
            // Đã có người nhấc máy kể từ lúc bật gọi lại: coi như xong.
            if (CallSessionBus.lastConnectedAtMs > autoRedialStartedAtMs) {
                stopAutoRedial()
                return
            }
            // Đang có cuộc gọi thì chờ, không đếm và không gọi chồng.
            if (CallSessionBus.allCalls.isNotEmpty()) {
                mainUiHandler.postDelayed(this, 1000L)
                return
            }
            if (autoRedialCountdownSec <= 0) {
                val target = autoRedialNumber ?: return
                autoRedialRemainingTries--
                if (autoRedialRemainingTries <= 0) {
                    stopAutoRedial()
                } else {
                    autoRedialCountdownSec = 15
                    mainUiHandler.postDelayed(this, 1000L)
                }
                repo.placeCall(target)
                return
            }
            autoRedialTv?.text = "Gọi lại ${VietnamesePhoneClassifier.formatDisplayNumber(autoRedialNumber)} sau ${autoRedialCountdownSec}s (còn $autoRedialRemainingTries lần)"
            autoRedialCountdownSec--
            mainUiHandler.postDelayed(this, 1000L)
        }
    }

    private var shieldStatsTv: TextView? = null
    private var shieldSubtitleTv: TextView? = null
    private var shieldWeeklyChart: ShieldWeeklyChartView? = null
    private var pendingPosterNumber: String = ""
    private val expandedAccordions = mutableSetOf<String>()
    private var permHintShown = false
    private val dismissRedialOffer = Runnable { if (!autoRedialActiveLoop) stopAutoRedial() }
    private var returningToCall = false
    private var listClearancePx = 0
    private var onboardingCardHost: FrameLayout? = null
    private var keypadCallLabelTv: TextView? = null
    private var keypadCallHintTv: TextView? = null
    private val callStateListener = object : CallSessionBus.Listener {
        override fun onCallUpdated(call: android.telecom.Call?, state: Int) {
            runOnUiThread { updateDynamicCapsuleStatus() }
        }

        override fun onCallEnded(rawNumber: String, durationMs: Long, wasIncoming: Boolean) {
            runOnUiThread { updateDynamicCapsuleStatus() }
        }
    }
    private var permCardHolder: FrameLayout? = null
    private var permBadgeTv: TextView? = null
    private var recentFilterRefreshFn: (() -> Unit)? = null
    private var simPillRefreshFn: (() -> Unit)? = null
    private var recordBadgeTv: TextView? = null
    private var lastSpamSyncTryMs = 0L

    /** Số SIM đang dùng, đọc lại mỗi khi mở app để không phải hỏi hệ thống ở từng phím bấm. */
    private var simCount = 0
    private val notesT9Cache = HashMap<String, String>()
    private var observersRegistered = false
    private val delayedRefresh = Runnable { if (!isFinishing && !isDestroyed) refreshDataAsync() }
    private val dataObserver = object : android.database.ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) {
            // Nhật ký được hệ thống ghi sau khi cuộc gọi kết thúc vài trăm mili giây; gom các lần đổi lại.
            mainUiHandler.removeCallbacks(delayedRefresh)
            mainUiHandler.postDelayed(delayedRefresh, 700L)
        }
    }

    private var insetTopPx = 0
    private var insetBottomPx = 0

    private val roleLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        rebuildShieldPageOnly()
    }

    private val permLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        registerDataObservers()
        refreshDataAsync()
        refreshPermissionCardIfShown()
        refreshRecordBadge()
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

    private val pickContactPosterLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        val targetNum = pendingPosterNumber
        pendingPosterNumber = ""
        if (uri != null && targetNum.isNotEmpty()) {
            runInBackground {
                val ok = ContactPosterStore.savePosterFromUri(this@MainDialerActivity, targetNum, uri)
                runOnUiThread {
                    Toast.makeText(
                        this@MainDialerActivity,
                        if (ok) "Đã gắn ảnh nền Contact Poster 3D cho số này!" else "Không thể đọc ảnh đã chọn.",
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        }
    }

    private val importEcosystemGlassLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            try {
                val txt = contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() } ?: ""
                val snap = EcosystemGlassBridge.parseSharedGlassJson(txt)
                if (snap != null) {
                    EcosystemGlassBridge.applyToPrefs(prefs, snap)
                    Toast.makeText(
                        this,
                        "Đã đồng bộ Kính (${snap.themeMode.label} · mờ ${snap.panelOpacityPct}% · nhòe ${snap.glassBlurRadius}px)",
                        Toast.LENGTH_LONG
                    ).show()
                    rebuildShell()
                } else {
                    Toast.makeText(this, "Tệp JSON giao diện kính không hợp lệ.", Toast.LENGTH_SHORT).show()
                }
            } catch (t: Throwable) {
                Toast.makeText(this, "Lỗi đọc tệp kính: ${t.message}", Toast.LENGTH_SHORT).show()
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
                        "Đã nạp kho Spam v${db.version} (${db.totalSpamRules} rác, ${db.verifiedUtilities.size} xác minh)",
                        Toast.LENGTH_LONG
                    ).show()
                    rebuildShieldPageOnly()
                    refreshDataAsync()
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

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackProgressed(backEvent: BackEventCompat) {
                val p = backEvent.progress.coerceIn(0f, 1f)
                if (isKeypadOpen) {
                    val sheetH = keypadDrawerSheet.height.toFloat().takeIf { it > 0f } ?: dp(380f).toFloat()
                    keypadDrawerSheet.translationY = sheetH * p * 0.55f
                    applyBlurFraction(1f - p * 0.55f)
                    applyDockMorphFraction(1f - p * 0.55f)
                } else if (currentTab != 0) {
                    val activePage = tabPages[currentTab] ?: return
                    val s = 1f - 0.055f * p
                    activePage.scaleX = s
                    activePage.scaleY = s
                    val dir = if (backEvent.swipeEdge == BackEventCompat.EDGE_LEFT) 1f else -1f
                    activePage.translationX = dir * dp(26f) * p
                }
            }

            override fun handleOnBackCancelled() {
                if (isKeypadOpen) {
                    animateBlurTo(1f)
                    animateDockMorphTo(1f)
                    UnifiedGlassTokens.springTo(keypadDrawerSheet, DynamicAnimation.TRANSLATION_Y, 0f, 290f, 0.80f)
                } else if (currentTab != 0) {
                    val activePage = tabPages[currentTab] ?: return
                    UnifiedGlassTokens.springTo(activePage, DynamicAnimation.SCALE_X, 1f, 300f, 0.80f)
                    UnifiedGlassTokens.springTo(activePage, DynamicAnimation.SCALE_Y, 1f, 300f, 0.80f)
                    UnifiedGlassTokens.springTo(activePage, DynamicAnimation.TRANSLATION_X, 0f, 300f, 0.80f)
                }
            }

            override fun handleOnBackPressed() {
                if (isKeypadOpen) {
                    setKeypadOpen(false, animate = true)
                } else if (currentTab != 0) {
                    tabPages[currentTab]?.apply {
                        scaleX = 1f
                        scaleY = 1f
                        translationX = 0f
                    }
                    switchToTab(0, animate = true)
                } else {
                    isEnabled = false
                    onBackPressedDispatcher.onBackPressed()
                }
            }
        })

        simCount = repo.getSimPhoneAccounts().size
        requestInitialPermissions()
        currentTab = savedInstanceState?.getInt(STATE_TAB, 0) ?: 0
        // Khi hệ thống dựng lại màn hình thì không xử lý lại ý định cũ (số đã gọi sẽ hiện lại).
        val openedFromTel = savedInstanceState == null && handleIncomingDialIntent(intent)
        rebuildShell()
        window.decorView.post { maybeShowOnboarding() }
        if (openedFromTel) {
            setKeypadOpen(true, animate = true)
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt(STATE_TAB, currentTab)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (handleIncomingDialIntent(intent)) {
            openTab(0)
            keypadRefreshFn?.invoke()
            setKeypadOpen(true, animate = true)
        }
    }

    override fun onDestroy() {
        mainUiHandler.removeCallbacksAndMessages(null)
        if (observersRegistered) contentResolver.unregisterContentObserver(dataObserver)
        dockMorphAnim?.cancel()
        blurMorphAnim?.cancel()
        ioExecutor.shutdownNow()
        super.onDestroy()
    }

    override fun onPause() {
        CallSessionBus.isMainUiVisible = false
        CallSessionBus.removeListener(callStateListener)
        // Rời app khi đang gọi: hiện viên thuốc nổi để quay lại cuộc gọi từ màn hình khác.
        if (!returningToCall && CallSessionBus.hasLiveCall() &&
            prefs.floatingMiniCapsuleEnabled && !isChangingConfigurations
        ) {
            mainUiHandler.postDelayed({
                if (!CallSessionBus.isMainUiVisible && !CallSessionBus.isInCallUiVisible && CallSessionBus.hasLiveCall()) {
                    CallSessionBus.showFloatingCapsule(CallSessionBus.lastCapsuleLabel)
                }
            }, 600L)
        }
        super.onPause()
    }

    override fun onResume() {
        super.onResume()
        returningToCall = false
        CallSessionBus.isMainUiVisible = true
        CallSessionBus.addListener(callStateListener)
        // Trong app đã có thanh "Đang gọi" nên ẩn viên thuốc nổi để không chồng lên nhau.
        if (CallSessionBus.hasLiveCall()) CallSessionBus.hideFloatingCapsule()
        val sims = repo.getSimPhoneAccounts().size
        if (sims != simCount) {
            simCount = sims
            simPillRefreshFn?.invoke()
            updateKeypadCallLabels()
        }
        registerDataObservers()
        updateDynamicCapsuleStatus()
        refreshShieldStats()
        refreshPermissionCardIfShown()
        refreshRecordBadge()
        refreshDataAsync()
        if (currentTab == 0) markMissedCallsSeen()
        AppShortcutPublisher.refreshDynamicShortcuts(this, prefs)
        SlateGlassDialerWidgetProvider.refreshAllWidgets(this)
        CallSessionBus.pendingAutoRedialNumber?.let { busyNum ->
            CallSessionBus.pendingAutoRedialNumber = null
            showAutoRedialOffer(busyNum)
        }
    }

    private fun registerDataObservers() {
        if (observersRegistered) return
        if (!repo.hasPermission(Manifest.permission.READ_CALL_LOG) || !repo.hasPermission(Manifest.permission.READ_CONTACTS)) return
        try {
            contentResolver.registerContentObserver(CallLog.Calls.CONTENT_URI, true, dataObserver)
            contentResolver.registerContentObserver(ContactsContract.Contacts.CONTENT_URI, true, dataObserver)
            observersRegistered = true
        } catch (_: Throwable) {
        }
    }

    /** Người dùng đang nhìn mục Gần đây: xóa thông báo nhỡ và đánh dấu đã xem, như app gốc. */
    private fun markMissedCallsSeen() {
        MissedCallNotifier.clearAll(this)
        runInBackground { repo.markMissedCallsSeen() }
    }

    /** Bỏ qua việc nền nếu màn hình đã đóng, thay vì làm app dừng đột ngột. */
    private fun runInBackground(block: () -> Unit) {
        try {
            ioExecutor.execute(block)
        } catch (_: java.util.concurrent.RejectedExecutionException) {
        }
    }

    private fun refreshDataAsync() {
        val nowMs = System.currentTimeMillis()
        if (prefs.autoDailySpamSync && nowMs - prefs.communitySpamDbSyncedAtMs > 24L * 3600L * 1000L &&
            nowMs - lastSpamSyncTryMs > 30L * 60L * 1000L
        ) {
            lastSpamSyncTryMs = nowMs
            CommunitySpamDbManager.syncFromGitHub(this) { res ->
                res.onSuccess {
                    if (!isFinishing && !isDestroyed) {
                        rebuildShieldPageOnly()
                        refreshDataAsync()
                    }
                }
            }
        }
        val shouldSyncSystem = prefs.autoSyncSystemBlocked &&
            nowMs - lastAutoSyncMs > 60_000L &&
            SystemBlockedNumberSync.canAccess(this)
        if (shouldSyncSystem) lastAutoSyncMs = nowMs

        runInBackground {
            if (shouldSyncSystem) {
                try {
                    SystemBlockedNumberSync.syncTwoWay(this@MainDialerActivity)
                } catch (_: Throwable) {
                }
            }
            val loadedContacts = repo.loadContacts()
            val loadedCalls = repo.loadRecentCalls()
            cachedContacts = loadedContacts
            cachedRecentCalls = loadedCalls

            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                applyRecentCallsFilter()
                applyContactsFilter()
                refreshFavoritesStrip()
                refreshRecentBlockedCard()
                keypadRefreshFn?.invoke()
                refreshShieldStats()
            }
        }
    }

    private fun handleIncomingDialIntent(i: Intent?): Boolean {
        if (i == null) return false
        when (i.action) {
            ACTION_OPEN_KEYPAD -> {
                openTab(0)
                return true
            }
            ACTION_OPEN_MISSED -> {
                MissedCallNotifier.clearAll(this)
                recentFilterIndex = 1
                closeKeypadIfOpen()
                openTab(0)
                if (::pageHost.isInitialized) {
                    recentFilterRefreshFn?.invoke()
                    applyRecentCallsFilter()
                }
                return false
            }
            ACTION_OPEN_CONTACTS -> {
                closeKeypadIfOpen()
                openTab(1)
                return false
            }
            ACTION_OPEN_SHIELD -> {
                closeKeypadIfOpen()
                openTab(2)
                return false
            }
            ACTION_TOGGLE_FOCUS -> {
                prefs.shieldProfile = if (prefs.shieldProfile == ShieldProfile.FOCUS_NIGHT) {
                    ShieldProfile.STANDARD
                } else {
                    ShieldProfile.FOCUS_NIGHT
                }
                SlateGlassDialerWidgetProvider.refreshAllWidgets(this)
                Toast.makeText(
                    this,
                    if (prefs.shieldProfile == ShieldProfile.FOCUS_NIGHT) "Đã bật chế độ Khiên Tập trung"
                    else "Đã chuyển về Khiên Tiêu chuẩn",
                    Toast.LENGTH_SHORT
                ).show()
                if (::pageHost.isInitialized) {
                    updateDynamicCapsuleStatus()
                    rebuildShieldPageOnly()
                }
                return false
            }
            ACTION_AUTO_REDIAL_PROMPT -> {
                val busyNum = i.getStringExtra(EXTRA_AUTO_REDIAL_NUMBER)
                if (!busyNum.isNullOrBlank()) {
                    CallSessionBus.pendingAutoRedialNumber = busyNum
                    if (::rootFrame.isInitialized) {
                        CallSessionBus.pendingAutoRedialNumber = null
                        showAutoRedialOffer(busyNum)
                    }
                }
                return false
            }
        }
        val data = i.data
        if (data == null) {
            // Ứng dụng khác mở trình gọi mà không kèm số: hiện bàn phím trống.
            if (i.action != Intent.ACTION_DIAL) return false
            openTab(0)
            return true
        }
        if (data.scheme == "tel") {
            val num = data.schemeSpecificPart?.substringBefore(";phone-context")?.filter { it in DIALABLE_CHARS } ?: ""
            if (num.isNotEmpty()) {
                dialedDigits.clear().append(num)
                openTab(0)
                return true
            }
        }
        return false
    }

    /** Chuyển tab ngay; nếu giao diện chưa dựng thì chỉ ghi nhớ tab sẽ mở. */
    private fun openTab(index: Int) {
        if (::pageHost.isInitialized) switchToTab(index, animate = false) else currentTab = index
    }

    private fun closeKeypadIfOpen() {
        if (::pageHost.isInitialized && isKeypadOpen) setKeypadOpen(false, animate = false)
    }

    private fun requestInitialPermissions() {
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
        if (::rootFrame.isInitialized && prefs.hapticStrengthPct > 0) {
            rootFrame.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
        }
        LiquidKeyAudioEngine.triggerScaledHaptic(this, prefs.hapticStrengthPct, 11L)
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

        // 1. Top Dynamic Liquid Glass Capsule (Pinned cleanly below status bar)
        topCapsuleHost = FrameLayout(this).apply {
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                dp(40f),
                Gravity.TOP
            )
        }
        dynamicCapsuleView = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14f), 0, dp(14f), 0)
            background = UnifiedGlassTokens.glassCard(palette, d, radiusDp = 17f, isCapsuleDock = true)
            elevation = dpf(4f)
        }
        dynamicCapsuleIcon = vecIcon(R.drawable.ic_shield_filled, 14f, palette.accentEmerald).apply {
            (layoutParams as LinearLayout.LayoutParams).marginEnd = dp(7f)
        }
        dynamicCapsuleText = TextView(this).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setTextColor(palette.textPrimary)
        }
        dynamicCapsuleView.addView(dynamicCapsuleIcon)
        dynamicCapsuleView.addView(dynamicCapsuleText)
        topCapsuleHost.addView(
            dynamicCapsuleView,
            FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, dp(32f), Gravity.CENTER)
        )

        // 2. Main 3-Tab Page Host (Blurred live via GPU RenderEffect when keypad drawer opens!)
        pageHost = FrameLayout(this).apply {
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        }

        tabPages[0] = buildCallLogHomeScreen()
        tabPages[1] = buildContactsScreen()
        tabPages[2] = buildShieldAndGesturesScreen()
        tabPages[3] = builtSettingsPage

        tabPages.forEachIndexed { idx, v ->
            if (v != null) {
                v.visibility = if (idx == currentTab) View.VISIBLE else View.GONE
                pageHost.addView(
                    v,
                    FrameLayout.LayoutParams(
                        FrameLayout.LayoutParams.MATCH_PARENT,
                        FrameLayout.LayoutParams.MATCH_PARENT
                    )
                )
            }
        }

        // 2B. Tap-outside-to-dismiss scrim above the sliding keypad
        keypadScrimView = View(this).apply {
            setBackgroundColor(Color.argb(if (palette.isDark) 42 else 24, 0, 0, 0))
            alpha = if (isKeypadOpen) 1f else 0f
            visibility = if (isKeypadOpen) View.VISIBLE else View.GONE
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
            setOnClickListener {
                if (isKeypadOpen) {
                    triggerHaptic()
                    setKeypadOpen(false, animate = true)
                }
            }
        }

        // 3. Sliding 120Hz Smoked Liquid Glass T9 Keypad Drawer
        keypadDrawerSheet = buildSlidingKeypadDrawer(d)
        keypadDrawerSheet.visibility = if (isKeypadOpen) View.VISIBLE else View.GONE

        // 4. Floating Pill Bottom Dock ("viên thuốc" 3 tabs: Cuộc gọi · Danh bạ · Khiên AI)
        //    When keypad is closed: paired beside the circular Dialpad Trigger Orb.
        //    When keypad opens: circular orb smoothly collapses away so the centered pill dock
        //    sits cleanly beneath the single keypad collapse chevron (zero duplicate button!).
        bottomDockRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            elevation = dpf(16f)
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                dp(62f),
                Gravity.BOTTOM
            ).apply {
                marginStart = dp(16f)
                marginEnd = dp(16f)
                bottomMargin = dp(14f)
            }
        }

        val tabs = listOf(
            R.drawable.ic_nav_recents to "Gần đây",
            R.drawable.ic_nav_contacts to "Danh bạ",
            R.drawable.ic_nav_shield to "Khiên",
            R.drawable.ic_sliders to "Cài đặt"
        )
        floatingDock = FloatingGlassDockView(
            context = this,
            palette = palette,
            tabs = tabs,
            initialTab = currentTab,
            onTabReselected = {
                triggerHaptic()
                if (isKeypadOpen) {
                    setKeypadOpen(false, animate = true)
                } else {
                    scrollActivePageToTop()
                }
            }
        ) { targetIdx ->
            triggerHaptic()
            if (isKeypadOpen) {
                setKeypadOpen(false, animate = true)
            }
            switchToTab(targetIdx, animate = true)
        }.apply {
            layoutParams = LinearLayout.LayoutParams(0, dp(62f), 1f).apply {
                marginEnd = dp(10f)
            }
        }

        dialpadTriggerBtn = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(dp(62f), dp(62f))
            background = UnifiedGlassTokens.glassCard(
                palette = palette,
                density = d,
                radiusDp = 31f,
                tintColor = null,
                tintStrength = 0f,
                isCapsuleDock = true
            )
            elevation = dpf(12f)
            setOnClickListener {
                triggerHaptic()
                if (currentTab != 0) {
                    switchToTab(0, animate = true)
                }
                setKeypadOpen(true, animate = true)
            }
        }
        UnifiedGlassTokens.attachSpringPress(dialpadTriggerBtn)

        dialpadTriggerIcon = ImageView(this).apply {
            setImageResource(R.drawable.ic_nav_keypad)
            setColorFilter(palette.textPrimary)
            scaleType = ImageView.ScaleType.FIT_CENTER
        }
        dialpadTriggerBtn.addView(
            dialpadTriggerIcon,
            FrameLayout.LayoutParams(dp(23f), dp(23f), Gravity.CENTER)
        )

        bottomDockRow.addView(floatingDock)
        bottomDockRow.addView(dialpadTriggerBtn)

        val redialCard = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12f), dp(9f), dp(10f), dp(9f))
            val solidBase = android.graphics.drawable.GradientDrawable().apply {
                cornerRadius = dp(18f).toFloat()
                setColor(
                    Color.argb(
                        246,
                        Color.red(palette.bgBottom),
                        Color.green(palette.bgBottom),
                        Color.blue(palette.bgBottom)
                    )
                )
            }
            background = android.graphics.drawable.LayerDrawable(
                arrayOf<android.graphics.drawable.Drawable>(
                    solidBase,
                    UnifiedGlassTokens.glassCard(palette, d, radiusDp = 18f, tintColor = palette.accentAmber, tintStrength = 0.26f, isCapsuleDock = true)
                )
            )
            elevation = dpf(14f)
            visibility = View.GONE
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM
            ).apply {
                marginStart = dp(16f)
                marginEnd = dp(16f)
                bottomMargin = dp(92f)
            }
        }
        redialCard.addView(vecIcon(R.drawable.ic_redial_loop, 16f, palette.accentAmber).apply {
            (layoutParams as LinearLayout.LayoutParams).marginEnd = dp(8f)
        })
        val rTv = TextView(this).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(palette.textPrimary)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(8f) }
        }
        val rStartBtn = TextView(this).apply {
            text = "Gọi lại 3x"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(Color.WHITE)
            setPadding(dp(10f), dp(6f), dp(10f), dp(6f))
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { marginEnd = dp(6f) }
            background = UnifiedGlassTokens.luminousActionButton(palette.accentEmerald, palette.accentEmeraldDeep, d, radiusDp = 12f)
            setOnClickListener {
                triggerHaptic()
                startAutoRedialLoop()
            }
        }
        val rCloseBtn = TextView(this).apply {
            text = "Hủy"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            setTextColor(palette.textSecondary)
            setPadding(dp(8f), dp(6f), dp(8f), dp(6f))
            background = UnifiedGlassTokens.glassCard(palette, d, radiusDp = 12f)
            setOnClickListener {
                triggerHaptic()
                stopAutoRedial()
            }
        }
        redialCard.addView(rTv)
        redialCard.addView(rStartBtn)
        redialCard.addView(rCloseBtn)
        autoRedialBanner = redialCard
        autoRedialTv = rTv
        autoRedialActionBtn = rStartBtn

        rootFrame.addView(pageHost)
        bottomFadeScrim = View(this).apply {
            isClickable = false
            background = android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(
                    Color.TRANSPARENT,
                    Color.argb(
                        225,
                        Color.red(palette.bgBottom),
                        Color.green(palette.bgBottom),
                        Color.blue(palette.bgBottom)
                    )
                )
            )
        }
        rootFrame.addView(
            bottomFadeScrim,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                dp(130f),
                Gravity.BOTTOM
            )
        )
        rootFrame.addView(keypadScrimView)
        rootFrame.addView(topCapsuleHost)
        rootFrame.addView(redialCard)
        rootFrame.addView(keypadDrawerSheet)
        rootFrame.addView(bottomDockRow)

        ViewCompat.setOnApplyWindowInsetsListener(rootFrame) { _, insets ->
            val sysBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            insetTopPx = sysBars.top
            insetBottomPx = sysBars.bottom

            (topCapsuleHost.layoutParams as FrameLayout.LayoutParams).topMargin = insetTopPx + dp(2f)
            (autoRedialBanner?.layoutParams as? FrameLayout.LayoutParams)?.bottomMargin = insetBottomPx + dp(92f)
            pageHost.setPadding(0, insetTopPx + dp(42f), 0, 0)
            (bottomFadeScrim.layoutParams as FrameLayout.LayoutParams).height = insetBottomPx + dp(130f)
            listClearancePx = insetBottomPx + dp(96f)
            tabPages.forEach { page -> if (page != null) applyBottomClearance(page, listClearancePx) }
            (bottomDockRow.layoutParams as FrameLayout.LayoutParams).bottomMargin = insetBottomPx + dp(10f)
            keypadDrawerSheet.setPadding(dp(16f), dp(10f), dp(16f), insetBottomPx + dp(84f))

            rootFrame.requestLayout()
            insets
        }

        setContentView(rootFrame)
        ViewCompat.requestApplyInsets(rootFrame)
        applyDockMorphFraction(if (isKeypadOpen) 1f else 0f)
        applyBlurFraction(if (isKeypadOpen) 1f else 0f)
        updateDynamicCapsuleStatus()
        refreshDataAsync()
    }

    /**
     * Progressive 120Hz GPU Blur synced smoothly to keypad open/close/drag progress (0f..1f).
     * Quantized in 1.5px steps to avoid GPU shader churn while keeping liquid-smooth transitions.
     */
    private fun applyBlurFraction(progress: Float) {
        val clamped = progress.coerceIn(0f, 1f)
        currentBlurProgress = clamped

        if (::keypadScrimView.isInitialized) {
            keypadScrimView.alpha = clamped
            keypadScrimView.visibility = if (clamped > 0.01f) View.VISIBLE else View.GONE
        }

        if (!::pageHost.isInitialized) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val allowBlur = !UnifiedGlassTokens.isPowerSaveMode(this) && prefs.glassBlurRadius > 0
            val maxR = (prefs.glassBlurRadius.coerceIn(0, 80) / 80f) * 16f
            val targetR = if (allowBlur) maxR * clamped else 0f
            val step = (targetR / 1.5f).roundToInt()
            if (step != lastAppliedBlurStep) {
                lastAppliedBlurStep = step
                if (step <= 0) {
                    pageHost.setRenderEffect(null)
                } else {
                    val r = step * 1.5f
                    pageHost.setRenderEffect(RenderEffect.createBlurEffect(r, r, Shader.TileMode.CLAMP))
                }
            }
        }
    }

    private fun animateBlurTo(target: Float) {
        blurMorphAnim?.cancel()
        val holder = FloatValueHolder(currentBlurProgress * 100f)
        blurMorphAnim = SpringAnimation(holder).apply {
            spring = SpringForce(target * 100f).apply {
                stiffness = 280f
                dampingRatio = 0.92f
            }
            addUpdateListener { _, v, _ ->
                applyBlurFraction(v / 100f)
            }
            start()
        }
    }

    /**
     * Morphs bottomDockRow smoothly between:
     * - progress = 0f (Keypad Closed): 3-tab pill on left + 62dp circular Dialpad Trigger Orb on right
     * - progress = 1f (Keypad Open):   Circular orb smoothly collapses out, 3-tab pill expands symmetrically centered
     */
    private fun applyDockMorphFraction(progress: Float) {
        val p = progress.coerceIn(0f, 1f)
        dockMorphProgress = p
        if (!::bottomDockRow.isInitialized) return

        val orbW = (dp(62f) * (1f - p)).roundToInt().coerceAtLeast(0)
        val gapPx = (dp(10f) * (1f - p)).roundToInt().coerceAtLeast(0)
        val sideMargin = (dp(16f) + dp(12f) * p).roundToInt()

        val rowLp = bottomDockRow.layoutParams as FrameLayout.LayoutParams
        if (rowLp.marginStart != sideMargin || rowLp.marginEnd != sideMargin) {
            rowLp.marginStart = sideMargin
            rowLp.marginEnd = sideMargin
            bottomDockRow.layoutParams = rowLp
        }

        val dockLp = floatingDock.layoutParams as LinearLayout.LayoutParams
        if (dockLp.marginEnd != gapPx) {
            dockLp.marginEnd = gapPx
            floatingDock.layoutParams = dockLp
        }

        val orbLp = dialpadTriggerBtn.layoutParams as LinearLayout.LayoutParams
        if (orbLp.width != orbW) {
            orbLp.width = orbW
            dialpadTriggerBtn.layoutParams = orbLp
        }

        val orbVis = 1f - p
        dialpadTriggerBtn.alpha = (orbVis * orbVis).coerceIn(0f, 1f)
        val orbScale = 0.55f + 0.45f * orbVis
        dialpadTriggerBtn.scaleX = orbScale
        dialpadTriggerBtn.scaleY = orbScale
        dialpadTriggerBtn.isEnabled = p < 0.25f
        dialpadTriggerBtn.visibility = if (orbW <= 1) View.GONE else View.VISIBLE
        floatingDock.invalidate()
    }

    private fun animateDockMorphTo(target: Float) {
        dockMorphAnim?.cancel()
        val holder = FloatValueHolder(dockMorphProgress * 100f)
        dockMorphAnim = SpringAnimation(holder).apply {
            spring = SpringForce(target * 100f).apply {
                stiffness = 290f
                dampingRatio = 0.84f
            }
            addUpdateListener { _, v, _ ->
                applyDockMorphFraction(v / 100f)
            }
            start()
        }
    }

    private fun setKeypadOpen(open: Boolean, animate: Boolean) {
        if (isKeypadOpen == open && keypadDrawerSheet.visibility == (if (open) View.VISIBLE else View.GONE)) {
            return
        }
        isKeypadOpen = open

        // Only re-filter call log if there are actually typed digits (eliminates opening-frame RecyclerView stutter!)
        if (dialedDigits.isNotEmpty()) {
            applyRecentCallsFilter()
        }

        if (animate) {
            animateDockMorphTo(if (open) 1f else 0f)
            animateBlurTo(if (open) 1f else 0f)
        } else {
            dockMorphAnim?.cancel()
            blurMorphAnim?.cancel()
            applyDockMorphFraction(if (open) 1f else 0f)
            applyBlurFraction(if (open) 1f else 0f)
        }

        if (open) {
            keypadRefreshFn?.invoke()
            if (animate) {
                keypadDrawerSheet.setLayerType(View.LAYER_TYPE_HARDWARE, null)
                if (keypadDrawerSheet.height > 0) {
                    keypadDrawerSheet.visibility = View.VISIBLE
                    keypadDrawerSheet.translationY = keypadDrawerSheet.height.toFloat()
                    keypadDrawerSheet.alpha = 0.82f
                    UnifiedGlassTokens.springTo(keypadDrawerSheet, DynamicAnimation.TRANSLATION_Y, 0f, 290f, 0.82f) {
                        keypadDrawerSheet.setLayerType(View.LAYER_TYPE_NONE, null)
                    }
                    UnifiedGlassTokens.springTo(keypadDrawerSheet, DynamicAnimation.ALPHA, 1f, 340f, 0.95f)
                } else {
                    // Use OnPreDrawListener returning false to guarantee ZERO 1-frame flash at y = 0!
                    keypadDrawerSheet.visibility = View.VISIBLE
                    keypadDrawerSheet.alpha = 0f
                    keypadDrawerSheet.viewTreeObserver.addOnPreDrawListener(object : ViewTreeObserver.OnPreDrawListener {
                        override fun onPreDraw(): Boolean {
                            keypadDrawerSheet.viewTreeObserver.removeOnPreDrawListener(this)
                            if (!isKeypadOpen) return true
                            val startY = keypadDrawerSheet.height.toFloat().takeIf { it > 0f } ?: dp(380f).toFloat()
                            keypadDrawerSheet.translationY = startY
                            keypadDrawerSheet.alpha = 0.82f
                            UnifiedGlassTokens.springTo(keypadDrawerSheet, DynamicAnimation.TRANSLATION_Y, 0f, 290f, 0.82f) {
                                keypadDrawerSheet.setLayerType(View.LAYER_TYPE_NONE, null)
                            }
                            UnifiedGlassTokens.springTo(keypadDrawerSheet, DynamicAnimation.ALPHA, 1f, 340f, 0.95f)
                            return false
                        }
                    })
                }
            } else {
                keypadDrawerSheet.visibility = View.VISIBLE
                keypadDrawerSheet.translationY = 0f
                keypadDrawerSheet.alpha = 1f
            }
        } else {
            if (animate && keypadDrawerSheet.visibility == View.VISIBLE) {
                keypadDrawerSheet.setLayerType(View.LAYER_TYPE_HARDWARE, null)
                val targetY = keypadDrawerSheet.height.toFloat().takeIf { it > 0f } ?: dp(380f).toFloat()
                UnifiedGlassTokens.springTo(
                    view = keypadDrawerSheet,
                    property = DynamicAnimation.TRANSLATION_Y,
                    finalValue = targetY,
                    stiffness = 320f,
                    dampingRatio = 0.88f
                ) {
                    keypadDrawerSheet.setLayerType(View.LAYER_TYPE_NONE, null)
                    if (!isKeypadOpen) {
                        keypadDrawerSheet.visibility = View.GONE
                        keypadDrawerSheet.translationY = 0f
                    }
                }
                UnifiedGlassTokens.springTo(keypadDrawerSheet, DynamicAnimation.ALPHA, 0.72f, 320f, 0.95f)
            } else {
                keypadDrawerSheet.visibility = View.GONE
                keypadDrawerSheet.translationY = 0f
                keypadDrawerSheet.alpha = 1f
            }
        }
    }

    private fun switchToTab(targetIdx: Int, animate: Boolean) {
        val prevIdx = currentTab
        if (prevIdx == targetIdx) return
        val dir = if (targetIdx > prevIdx) 1f else -1f
        currentTab = targetIdx
        if (targetIdx == 0 && CallSessionBus.isMainUiVisible) markMissedCallsSeen()
        floatingDock.selectTab(targetIdx, animate = animate)
        updateDynamicCapsuleStatus()

        val prevView = tabPages[prevIdx]
        val nextView = tabPages[targetIdx] ?: return

        tabPages.forEachIndexed { index, page ->
            if (page != null && index != prevIdx && index != targetIdx) {
                page.animate().cancel()
                page.visibility = View.GONE
                page.alpha = 1f
            }
        }
        nextView.animate().cancel()
        nextView.translationX = 0f
        nextView.scaleX = 1f
        nextView.scaleY = 1f

        if (animate && !UnifiedGlassTokens.reduceMotion) {
            // Cả ba tab dùng chung một hiệu ứng: trang cũ tắt nhanh rồi trang mới trượt nhẹ lên,
            // hai trang không chồng bóng lên nhau.
            prevView?.animate()?.cancel()
            nextView.visibility = View.VISIBLE
            nextView.alpha = 0f
            nextView.translationY = dp(14f).toFloat()
            prevView?.animate()?.alpha(0f)?.setStartDelay(0L)?.setDuration(70L)?.withEndAction {
                if (currentTab != prevIdx) {
                    prevView.visibility = View.GONE
                    prevView.alpha = 1f
                    prevView.translationX = 0f
                }
            }?.start()
            nextView.animate()
                .alpha(1f)
                .translationY(0f)
                .setStartDelay(70L)
                .setDuration(190L)
                .setInterpolator(android.view.animation.DecelerateInterpolator())
                .start()
        } else {
            prevView?.animate()?.cancel()
            prevView?.visibility = View.GONE
            prevView?.alpha = 1f
            nextView.alpha = 1f
            nextView.translationY = 0f
            nextView.visibility = View.VISIBLE
        }
    }

    private fun rebuildShieldPageOnly() {
        val old = tabPages[2]
        if (old != null) pageHost.removeView(old)
        val fresh = buildShieldAndGesturesScreen()
        applyBottomClearance(fresh, listClearancePx)
        fresh.visibility = if (currentTab == 2) View.VISIBLE else View.GONE
        tabPages[2] = fresh
        pageHost.addView(
            fresh,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        )
        tabPages[3]?.let { pageHost.removeView(it) }
        builtSettingsPage?.let { settings ->
            applyBottomClearance(settings, listClearancePx)
            settings.visibility = if (currentTab == 3) View.VISIBLE else View.GONE
            tabPages[3] = settings
            pageHost.addView(
                settings,
                FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT
                )
            )
        }
        updateDynamicCapsuleStatus()
    }

    private fun rebuildKeypadDrawerOnly() {
        val wasOpen = isKeypadOpen
        rootFrame.removeView(keypadDrawerSheet)
        keypadDrawerSheet = buildSlidingKeypadDrawer(resources.displayMetrics.density)
        keypadDrawerSheet.setPadding(dp(16f), dp(10f), dp(16f), insetBottomPx + dp(84f))
        keypadDrawerSheet.visibility = if (wasOpen) View.VISIBLE else View.GONE
        // Insert right below bottomDockRow
        val dockIdx = rootFrame.indexOfChild(bottomDockRow).coerceAtLeast(0)
        rootFrame.addView(keypadDrawerSheet, dockIdx)
        keypadRefreshFn?.invoke()
    }

    /** Cho danh sách cuộn xuống dưới thanh điều hướng nhưng mục cuối vẫn kéo lên được trên thanh. */
    private fun applyBottomClearance(v: View, bottomPx: Int) {
        when (v) {
            is RecyclerView -> {
                v.clipToPadding = false
                v.setPadding(v.paddingLeft, v.paddingTop, v.paddingRight, bottomPx)
            }
            is ScrollView -> {
                v.clipToPadding = false
                v.setPadding(v.paddingLeft, v.paddingTop, v.paddingRight, bottomPx)
            }
            is android.view.ViewGroup -> {
                for (i in 0 until v.childCount) applyBottomClearance(v.getChildAt(i), bottomPx)
            }
            else -> {}
        }
    }

    /** Mã đặc biệt: *#06# mở thông tin thiết bị (IMEI), *#*#mã#*#* gửi mã bí mật cho hệ thống. */
    private fun handleSpecialDialCode(code: String): Boolean {
        if (code == "*#06#") {
            try {
                startActivity(Intent(android.provider.Settings.ACTION_DEVICE_INFO_SETTINGS))
                Toast.makeText(this, "IMEI nằm trong phần Thông tin thiết bị", Toast.LENGTH_LONG).show()
            } catch (_: Exception) {
                return false
            }
            return true
        }
        val secret = DialCodes.secretCode(code)
        if (secret != null) return sendSecretCode(secret)
        // Mã kiểu *#800# của hãng: chỉ gửi khi có ứng dụng đăng ký, nếu không vẫn là mã nhà mạng.
        val short = DialCodes.shortSecretCode(code)
        if (short != null && hasSecretCodeReceiver(short)) return sendSecretCode(short)
        if (DialCodes.isHiddenAppsCode(code)) return openHiddenApps(code)
        return false
    }

    /**
     * "Ẩn ứng dụng" của ColorOS chỉ mở khi phím # cuối cùng được bấm ngay trong app Điện thoại gốc;
     * điền sẵn cả mã thì app gốc không phản ứng. Vì vậy chừa lại phím # cuối cho người dùng bấm.
     */
    private fun openHiddenApps(code: String): Boolean {
        if (!openSystemDialer(code.dropLast(1))) {
            Toast.makeText(this, "Không mở được app Điện thoại gốc", Toast.LENGTH_SHORT).show()
            return false
        }
        Toast.makeText(this, "Bấm phím # để mở Ứng dụng ẩn", Toast.LENGTH_LONG).show()
        return true
    }

    private fun sendSecretCode(digits: String): Boolean = try {
        val telephony = getSystemService(Context.TELEPHONY_SERVICE) as? android.telephony.TelephonyManager
        telephony?.sendDialerSpecialCode(digits)
        true
    } catch (_: Exception) {
        false
    }

    private fun hasSecretCodeReceiver(digits: String): Boolean {
        val uri = android.net.Uri.parse("android_secret_code://$digits")
        return listOf("android.telephony.action.SECRET_CODE", "android.provider.Telephony.SECRET_CODE").any {
            packageManager.queryBroadcastReceivers(Intent(it, uri), 0).isNotEmpty()
        }
    }

    private fun openSystemDialer(code: String): Boolean = try {
        val telecom = getSystemService(Context.TELECOM_SERVICE) as? android.telecom.TelecomManager
        val systemDialer = telecom?.systemDialerPackage
        if (systemDialer == null || systemDialer == packageName) {
            false
        } else {
            startActivity(
                Intent(Intent.ACTION_DIAL, android.net.Uri.fromParts("tel", code, null)).setPackage(systemDialer)
            )
            true
        }
    } catch (_: Exception) {
        false
    }

    /** Nút Gọi trên bàn phím dùng SIM mặc định; nhấn giữ để gọi bằng SIM còn lại. */
    private fun updateKeypadCallLabels() {
        val label = keypadCallLabelTv ?: return
        val hint = keypadCallHintTv ?: return
        if (simCount >= 2) {
            // Số đã nhớ SIM riêng thì nút Gọi hiện đúng SIM sẽ dùng cho số đó.
            val slot = repo.resolveSmartSimSlot(DialCodes.withoutPostDial(dialedDigits.toString())).coerceIn(0, 1)
            label.text = "Gọi · SIM ${slot + 1}"
            hint.text = "Giữ để gọi SIM ${2 - slot}"
            hint.visibility = View.VISIBLE
        } else {
            label.text = "Gọi"
            hint.visibility = View.GONE
        }
    }

    /** Chạm lại tab đang mở thì cuộn về đầu trang. */
    private fun scrollActivePageToTop() {
        val page = tabPages[currentTab] ?: return
        fun findScrollable(v: View): View? {
            if (v is RecyclerView || v is ScrollView) return v
            if (v is android.view.ViewGroup) {
                for (i in 0 until v.childCount) {
                    val found = findScrollable(v.getChildAt(i))
                    if (found != null) return found
                }
            }
            return null
        }
        val reduce = UnifiedGlassTokens.reduceMotion
        when (val target = findScrollable(page)) {
            is RecyclerView -> {
                val first = (target.layoutManager as? LinearLayoutManager)?.findFirstVisibleItemPosition() ?: 0
                if (reduce || first > 15) target.scrollToPosition(0) else target.smoothScrollToPosition(0)
            }
            is ScrollView -> if (reduce) target.scrollTo(0, 0) else target.smoothScrollTo(0, 0)
            else -> {}
        }
    }

    private fun updateDynamicCapsuleStatus() {
        volumeControlStream = if (CallSessionBus.hasLiveCall()) android.media.AudioManager.STREAM_VOICE_CALL else android.media.AudioManager.USE_DEFAULT_STREAM_TYPE
        if (!::dynamicCapsuleText.isInitialized) return
        // Đang có cuộc gọi thì ẩn dải gọi lại để không chồng lên viên thuốc.
        if (CallSessionBus.hasLiveCall()) {
            autoRedialBanner?.visibility = View.GONE
        } else if (autoRedialActiveLoop) {
            autoRedialBanner?.visibility = View.VISIBLE
        }
        if (CallSessionBus.hasLiveCall()) {
            dynamicCapsuleIcon.setImageResource(R.drawable.ic_phone_filled)
            dynamicCapsuleIcon.setColorFilter(palette.accentEmerald)
            dynamicCapsuleText.text = "Đang gọi · chạm để quay lại"
            dynamicCapsuleView.contentDescription = "Đang trong cuộc gọi. Chạm để quay lại cuộc gọi"
            dynamicCapsuleView.setOnClickListener {
                triggerHaptic()
                returningToCall = true
                try {
                    startActivity(Intent(this, InCallActivity::class.java).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                    })
                } catch (_: Throwable) {
                }
            }
            return
        }
        dynamicCapsuleIcon.setImageResource(R.drawable.ic_shield_filled)
        dynamicCapsuleView.contentDescription = null
        dynamicCapsuleView.setOnClickListener(null)
        dynamicCapsuleView.isClickable = false
        if (prefs.shieldEnabled) {
            val schedActive = ShieldScheduleEvaluator.isScheduleActiveNow(prefs.getScheduleConfig())
            dynamicCapsuleIcon.setColorFilter(palette.accentEmerald)
            dynamicCapsuleText.text = when {
                schedActive -> "Khiên AI · Hẹn giờ Tập trung"
                currentTab == 2 -> "Khiên AI · Bảo vệ 24/7"
                prefs.blockedSpamCount == 0 -> "Khiên AI · Đang bảo vệ"
                else -> "Khiên AI · Đã chặn ${prefs.blockedSpamCount}"
            }
        } else {
            dynamicCapsuleIcon.setColorFilter(palette.textMuted)
            dynamicCapsuleText.text = "Khiên AI · Tạm tắt"
        }
    }

    private fun refreshShieldStats() {
        shieldStatsTv?.text = "${prefs.blockedSpamCount} cuộc gọi rác  ·  ${prefs.blockedScamCount} số lừa đảo"
        shieldSubtitleTv?.text = if (prefs.shieldEnabled) {
            "Đang hoạt động · Bảo vệ 24/7"
        } else {
            "Đang tạm tắt · Chạm công tắc để kích hoạt"
        }
        shieldWeeklyChart?.setStats(prefs.getLast7DaysStats())
    }

    // =========================================================================
    // TAB 0: UNIFIED CALL LOG HOME (Matches Video Frame 00:00.000!)
    // =========================================================================
    /**
     * Thanh tìm kiếm/bộ lọc "trả về nhanh" dùng chung cho cả ba tab: trượt theo ngón tay khi cuộn.
     * Vùng cuộn được cắt ngay mép dưới thanh, nên thanh không cần nền riêng và không đè lên nội dung.
     */
    private fun attachQuickReturnHeader(
        host: FrameLayout,
        header: View,
        scrollable: View,
        keepVisible: () -> Boolean
    ) {
        host.addView(
            header,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.TOP
            )
        )
        var offset = 0
        var snap: android.animation.ValueAnimator? = null

        fun updateClip() {
            if (scrollable.width == 0) return
            val visibleHeader = (header.height + offset).coerceAtLeast(0)
            scrollable.clipBounds = android.graphics.Rect(0, visibleHeader, scrollable.width, scrollable.height)
        }

        fun moveTo(value: Int) {
            offset = value.coerceIn(-header.height, 0)
            header.translationY = offset.toFloat()
            updateClip()
        }

        fun contentOffset(): Int = when (scrollable) {
            is RecyclerView -> scrollable.computeVerticalScrollOffset()
            else -> scrollable.scrollY
        }

        fun onScrollBy(dy: Int) {
            snap?.cancel()
            if (!scrollable.canScrollVertically(-1) || keepVisible()) moveTo(0) else moveTo(offset - dy)
        }

        fun settle() {
            val height = header.height
            if (height == 0 || offset == 0 || offset == -height) return
            val target = if (contentOffset() < height || offset > -height / 2) 0 else -height
            snap = android.animation.ValueAnimator.ofInt(offset, target).apply {
                duration = if (UnifiedGlassTokens.reduceMotion) 0L else 180L
                addUpdateListener { moveTo(it.animatedValue as Int) }
                start()
            }
        }

        when (scrollable) {
            is RecyclerView -> scrollable.addOnScrollListener(object : RecyclerView.OnScrollListener() {
                override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
                    onScrollBy(dy)
                }

                override fun onScrollStateChanged(recyclerView: RecyclerView, newState: Int) {
                    if (newState == RecyclerView.SCROLL_STATE_IDLE) settle()
                }
            })
            is ScrollView -> {
                val settleLater = Runnable { settle() }
                scrollable.setOnScrollChangeListener { _, _, scrollY, _, oldScrollY ->
                    onScrollBy(scrollY - oldScrollY)
                    scrollable.removeCallbacks(settleLater)
                    scrollable.postDelayed(settleLater, 140L)
                }
            }
        }

        header.addOnLayoutChangeListener { _, _, top, _, bottom, _, _, _, _ ->
            val height = bottom - top
            if (height > 0 && scrollable.paddingTop != height) {
                scrollable.post {
                    val atTop = !scrollable.canScrollVertically(-1)
                    (scrollable as? android.view.ViewGroup)?.clipToPadding = false
                    scrollable.setPadding(scrollable.paddingLeft, height, scrollable.paddingRight, scrollable.paddingBottom)
                    if (atTop) {
                        if (scrollable is RecyclerView) scrollable.scrollToPosition(0) else scrollable.scrollTo(0, 0)
                    }
                }
            }
        }
        scrollable.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            scrollable.post { updateClip() }
        }
    }

    private fun buildCallLogHomeScreen(): View {
        val d = resources.displayMetrics.density
        val wrapper = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16f), dp(2f), dp(16f), 0)
        }

        val headerRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        headerRow.addView(TextView(this).apply {
            text = "Gần đây"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 26f)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(palette.textPrimary)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        })

        // Dual-SIM Selector Pill cleanly placed in header row
        val simPill = TextView(this).apply {
            setPadding(dp(12f), dp(5f), dp(12f), dp(5f))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(palette.textPrimary)
            background = UnifiedGlassTokens.glassCard(palette, d, radiusDp = 14f)
            fun updateSimText() {
                text = if (simCount >= 2) "SIM ${prefs.preferredSimSlot + 1} ▾" else "SIM 1"
            }
            updateSimText()
            contentDescription = "Chọn SIM gọi mặc định"
            setOnClickListener {
                triggerHaptic()
                if (simCount >= 2) {
                    val simRows = (0 until simCount).map { slot ->
                        val selected = prefs.preferredSimSlot == slot
                        FloatingGlassContextPopup.MenuRow(
                            iconRes = R.drawable.ic_sim_card,
                            title = if (selected) "SIM ${slot + 1} · đang dùng" else "SIM ${slot + 1}",
                            accentColor = if (selected) palette.accentEmerald else null
                        ) {
                            prefs.preferredSimSlot = slot
                            updateSimText()
                            updateKeypadCallLabels()
                            Toast.makeText(
                                this@MainDialerActivity,
                                "Cuộc gọi mới sẽ dùng SIM ${slot + 1}",
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    }
                    FloatingGlassContextPopup.show(
                        context = this@MainDialerActivity,
                        palette = palette,
                        anchorView = this,
                        title = "Gọi mặc định bằng",
                        subtitle = "Áp dụng cho cuộc gọi mới từ bàn phím và danh bạ",
                        quickActions = emptyList(),
                        rows = simRows
                    )
                } else {
                    Toast.makeText(this@MainDialerActivity, "Thiết bị đang sử dụng 1 SIM", Toast.LENGTH_SHORT).show()
                }
            }
        }
        UnifiedGlassTokens.attachSpringPress(simPill)
        simPillRefreshFn = {
            simPill.text = if (simCount >= 2) "SIM ${prefs.preferredSimSlot + 1} ▾" else "SIM 1"
            simPill.visibility = if (simCount < 2) View.GONE else View.VISIBLE
        }
        simPillRefreshFn?.invoke()
        headerRow.addView(simPill)
        wrapper.addView(headerRow)

        val searchBoxRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(13f), dp(2f), dp(13f), dp(2f))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(40f)
            ).apply {
                topMargin = dp(10f)
                bottomMargin = dp(9f)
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

        val filterRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(35f)
            ).apply { bottomMargin = dp(10f) }
        }
        val filterNames = listOf("Tất cả", "Nhỡ", "Đã chặn")
        val filterBtns = mutableListOf<TextView>()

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
                    recentFilterRefreshFn?.invoke()
                    applyRecentCallsFilter()
                }
            }
            filterBtns.add(pill)
            filterRow.addView(pill)
        }
        recentFilterRefreshFn = {
            filterBtns.forEachIndexed { bIdx, btn ->
                val active = bIdx == recentFilterIndex
                btn.background = UnifiedGlassTokens.glassCard(
                    palette, d, radiusDp = 16f,
                    tintColor = if (active) palette.accentEmerald else null,
                    tintStrength = 0.28f
                )
                btn.setTextColor(if (active) palette.textPrimary else palette.textSecondary)
            }
        }
        recentFilterRefreshFn?.invoke()

        val listHost = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
        }
        val rv = RecyclerView(this).apply {
            layoutManager = LinearLayoutManager(this@MainDialerActivity)
            isVerticalScrollBarEnabled = false
            itemAnimator = null
            clipToPadding = false
            setPadding(0, dp(103f), 0, dp(24f))
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        }
        val adapter = CallLogAdapter(
            context = this,
            palette = palette,
            onRowClick = { grp, anchor ->
                triggerHaptic()
                showCallActionsSheet(grp, anchor)
            },
            onCallClick = { num ->
                triggerHaptic()
                repo.placeCall(num)
            }
        )
        rv.adapter = adapter
        callLogAdapter = adapter


        ItemTouchHelper(
            CallLogSwipeHelper(
                context = this,
                palette = palette,
                isEnabledProvider = { prefs.swipeActionsEnabled && !isKeypadOpen },
                rightActionProvider = { prefs.swipeRightAction },
                leftActionProvider = { prefs.swipeLeftAction },
                itemAt = { pos -> adapter.getItemAt(pos) },
                onSwipeTriggered = { grp, action ->
                    triggerHaptic()
                    executeSwipeAction(grp, action)
                }
            )
        ).attachToRecyclerView(rv)

        val emptyTv = TextView(this).apply {
            text = "Chưa có cuộc gọi nào trong mục này."
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
            setTextColor(palette.textSecondary)
            gravity = Gravity.CENTER
            visibility = View.GONE
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER
            )
        }
        recentEmptyTv = emptyTv

        listHost.addView(rv)
        listHost.addView(emptyTv)

        val collapsingHeader = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        collapsingHeader.addView(searchBoxRow)
        collapsingHeader.addView(buildFavoritesStrip())
        collapsingHeader.addView(filterRow)
        attachQuickReturnHeader(listHost, collapsingHeader, rv) { recentSearchQuery.isNotEmpty() }
        wrapper.addView(listHost)

        searchEdit.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                recentSearchQuery = s?.toString() ?: ""
                applyRecentCallsFilter()
            }
        })

        applyRecentCallsFilter()
        return wrapper
    }

    // =========================================================================
    // SLIDING 120Hz SMOKED LIQUID GLASS T9 KEYPAD DRAWER
    // (Matches Video Frame 00:01.000 + Keeps Floating Pill Dock Below!)
    // =========================================================================
    @SuppressLint("ClickableViewAccessibility")
    private fun buildSlidingKeypadDrawer(d: Float): LinearLayout {
        val sheet = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            elevation = dpf(11f)
            background = UnifiedGlassTokens.keypadSheetSurface(palette, d, topRadiusDp = 28f)
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM
            )
            // Consume touches so taps on keypad gaps don't click call log rows behind it
            isClickable = true
        }

        // Top interactive drag-to-close handle bar
        val handleArea = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(22f)
            )
        }
        val handlePill = View(this).apply {
            layoutParams = FrameLayout.LayoutParams(dp(38f), dp(4f), Gravity.CENTER)
            background = UnifiedGlassTokens.glassCard(palette, d, radiusDp = 2f)
        }
        handleArea.addView(handlePill)

        var dragStartY = 0f
        var dragStartTime = 0L
        handleArea.setOnTouchListener { _, ev ->
            val sheetH = sheet.height.toFloat().takeIf { it > 0f } ?: dp(380f).toFloat()
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    dragStartY = ev.rawY
                    dragStartTime = ev.eventTime
                    sheet.setLayerType(View.LAYER_TYPE_HARDWARE, null)
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dy = (ev.rawY - dragStartY).coerceAtLeast(0f)
                    sheet.translationY = dy
                    val openFrac = (1f - dy / sheetH).coerceIn(0f, 1f)
                    applyBlurFraction(openFrac)
                    applyDockMorphFraction(openFrac)
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    val dy = (ev.rawY - dragStartY).coerceAtLeast(0f)
                    val dt = (ev.eventTime - dragStartTime).coerceAtLeast(1L)
                    val velocityPxPerSec = (dy / dt) * 1000f
                    if (dy > dp(64f) || (abs(dy) > dp(24f) && velocityPxPerSec > dp(650f))) {
                        setKeypadOpen(false, animate = true)
                    } else {
                        animateBlurTo(1f)
                        animateDockMorphTo(1f)
                        UnifiedGlassTokens.springTo(sheet, DynamicAnimation.TRANSLATION_Y, 0f, 290f, 0.80f) {
                            sheet.setLayerType(View.LAYER_TYPE_NONE, null)
                        }
                    }
                    true
                }
                else -> false
            }
        }
        sheet.addView(handleArea)

        // Dialed Number Readout + T9 Smart Match / Clipboard Paste Pill
        val tvDigits = TextView(this).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 30f)
            typeface = Typeface.create("sans-serif-light", Typeface.NORMAL)
            letterSpacing = 0.04f
            setTextColor(palette.textPrimary)
            gravity = Gravity.CENTER
            maxLines = 1
            visibility = View.GONE
            setPadding(dp(12f), 0, dp(12f), dp(4f))
            setOnLongClickListener {
                val cur = dialedDigits.toString()
                if (cur.isNotEmpty()) {
                    triggerHaptic()
                    copyPhoneNumberToClipboard(cur)
                }
                true
            }
        }
        keypadDigitsTv = tvDigits

        val matchPill = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(dp(13f), dp(5f), dp(13f), dp(5f))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(8f) }
            background = UnifiedGlassTokens.glassCard(palette, d, radiusDp = 15f)
            visibility = View.GONE
        }
        val matchIcon = vecIcon(R.drawable.ic_nav_contacts, 14f, palette.accentEmerald).apply {
            (layoutParams as LinearLayout.LayoutParams).marginEnd = dp(6f)
        }
        val matchText = TextView(this).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setTextColor(palette.textPrimary)
        }
        matchPill.addView(matchIcon)
        matchPill.addView(matchText)
        keypadMatchPill = matchPill
        keypadMatchIcon = matchIcon
        keypadMatchTv = matchText

        fun refreshDialDisplay() {
            val raw = dialedDigits.toString()
            if (raw.isEmpty()) {
                tvDigits.visibility = View.GONE
                val clip = getClipboardPhoneNumber()
                if (clip != null) {
                    matchPill.visibility = View.VISIBLE
                    matchIcon.setImageResource(R.drawable.ic_phone_outline)
                    matchIcon.setColorFilter(palette.accentEmerald)
                    matchText.text = if (clip.isEmpty()) {
                        "Dán số từ khay nhớ"
                    } else {
                        "Dán số: ${VietnamesePhoneClassifier.formatDisplayNumber(clip)}"
                    }
                    matchPill.setOnClickListener {
                        triggerHaptic()
                        val number = clip.ifEmpty { readClipboardNumber().orEmpty() }
                        if (number.isEmpty()) {
                            Toast.makeText(this@MainDialerActivity, "Khay nhớ không có số điện thoại", Toast.LENGTH_SHORT).show()
                        } else {
                            dialedDigits.clear().append(number)
                            refreshDialDisplay()
                        }
                    }
                } else {
                    matchPill.visibility = View.GONE
                }
            } else {
                tvDigits.visibility = View.VISIBLE
                val shown = if (raw.any { it == ',' || it == ';' }) raw else VietnamesePhoneClassifier.formatDisplayNumber(raw)
                tvDigits.text = shown
                // Mã dài thì thu nhỏ chữ để luôn thấy trọn số vừa gõ.
                tvDigits.setTextSize(
                    TypedValue.COMPLEX_UNIT_SP,
                    when {
                        shown.length <= 14 -> 30f
                        shown.length <= 19 -> 24f
                        shown.length <= 26 -> 18f
                        else -> 13.5f
                    }
                )

                val isDialCode = raw.any { it == '*' || it == '#' }
                val matched = cachedContacts.firstOrNull {
                    if (isDialCode) it.normalizedNumber == raw
                    else VietnameseT9Matcher.matches(raw, it.normalizedNumber, it.t9Digits)
                }
                val noteOrTagMatch: Pair<String, String>? = if (matched == null && raw.length >= 2 && !isDialCode) {
                    val notes = prefs.getAllCallNotes()
                    val tags = prefs.getAllUserTagLabels()
                    notes.entries.firstOrNull { (num, note) ->
                        VietnameseT9Matcher.matches(raw, num, VietnameseT9Matcher.nameToT9Digits(note))
                    }?.let { it.key to "Ghi chú: ${it.value.take(26)}" }
                        ?: tags.entries.firstOrNull { (num, tag) ->
                            VietnameseT9Matcher.matches(raw, num, VietnameseT9Matcher.nameToT9Digits(tag))
                        }?.let { it.key to "Nhãn: ${it.value.take(26)}" }
                } else null

                if (matched != null) {
                    matchPill.visibility = View.VISIBLE
                    matchIcon.setImageResource(R.drawable.ic_nav_contacts)
                    matchIcon.setColorFilter(palette.accentEmerald)
                    matchText.text = "${matched.name} · ${matched.phoneNumber}"
                    matchPill.setOnClickListener {
                        triggerHaptic()
                        dialedDigits.clear().append(matched.normalizedNumber)
                        refreshDialDisplay()
                    }
                } else if (noteOrTagMatch != null) {
                    matchPill.visibility = View.VISIBLE
                    matchIcon.setImageResource(R.drawable.ic_call_note)
                    matchIcon.setColorFilter(palette.accentAmber)
                    matchText.text = "${noteOrTagMatch.second} · ${VietnamesePhoneClassifier.formatDisplayNumber(noteOrTagMatch.first)}"
                    matchPill.setOnClickListener {
                        triggerHaptic()
                        dialedDigits.clear().append(noteOrTagMatch.first)
                        refreshDialDisplay()
                    }
                } else {
                    val carrier = VietnamesePhoneClassifier.detectVietnameseCarrier(
                        VietnamesePhoneClassifier.normalizeNumber(raw)
                    )
                    matchPill.visibility = View.VISIBLE
                    val verdict = if (raw.length >= 8) {
                        try { repo.evaluateNumber(raw) } catch (e: Exception) { null }
                    } else null
                    if (isDialCode) {
                        matchIcon.setImageResource(R.drawable.ic_phone_outline)
                        matchIcon.setColorFilter(palette.accentAmber)
                        matchPill.setOnClickListener(null)
                        when {
                            DialCodes.isHiddenAppsCode(raw) -> {
                                matchText.text = "Mã Ẩn ứng dụng · chạm để mở app Điện thoại gốc"
                                matchPill.setOnClickListener {
                                    triggerHaptic()
                                    if (openHiddenApps(raw)) {
                                        dialedDigits.clear()
                                        refreshDialDisplay()
                                    }
                                }
                            }
                            DialCodes.isCompleteCarrierCode(raw) -> matchText.text = "Mã nhà mạng · bấm Gọi để thực hiện"
                            else -> matchText.text = "Đang nhập mã · kết thúc bằng phím #"
                        }
                    } else if (verdict != null && (verdict.trustLevel == CallerTrustLevel.VERIFIED_UTILITY ||
                            verdict.trustLevel == CallerTrustLevel.SUSPICIOUS_ANNOY ||
                            verdict.trustLevel == CallerTrustLevel.SCAM_BLOCKED)) {
                        val verdictTag = when (verdict.trustLevel) {
                            CallerTrustLevel.VERIFIED_UTILITY -> "ĐÃ XÁC MINH"
                            CallerTrustLevel.SUSPICIOUS_ANNOY -> "NGHI NGỜ"
                            else -> "CẢNH BÁO"
                        }
                        matchIcon.setImageResource(R.drawable.ic_shield_filled)
                        matchIcon.setColorFilter(UnifiedGlassTokens.trustAccentColor(verdict.trustLevel, palette))
                        matchText.text = "$verdictTag · ${verdict.categoryLabel}"
                        matchPill.setOnClickListener {
                            triggerHaptic()
                            showCreateContactSheet(prefillPhone = raw)
                        }
                    } else if (raw.length >= 6) {
                        matchIcon.setImageResource(R.drawable.ic_person_add)
                        matchIcon.setColorFilter(palette.accentEmerald)
                        matchText.text = "$carrier  ·  + Lưu danh bạ"
                        matchPill.setOnClickListener {
                            triggerHaptic()
                            showCreateContactSheet(prefillPhone = raw)
                        }
                    } else {
                        matchIcon.setImageResource(R.drawable.ic_shield_filled)
                        matchIcon.setColorFilter(palette.textSecondary)
                        matchText.text = carrier
                        matchPill.setOnClickListener(null)
                    }
                }
            }
            updateKeypadCallLabels()
            applyRecentCallsFilter()
        }
        keypadRefreshFn = ::refreshDialDisplay

        sheet.addView(tvDigits)
        sheet.addView(matchPill)

        // 4x3 Squircle Liquid Glass T9 Keys
        val rows = listOf(
            listOf("1" to "∞", "2" to "ABC", "3" to "DEF"),
            listOf("4" to "GHI", "5" to "JKL", "6" to "MNO"),
            listOf("7" to "PQRS", "8" to "TUV", "9" to "WXYZ"),
            listOf("*" to ",", "0" to "+", "#" to ";")
        )
        val keyH = dp(54f)
        val gap = dp(9f)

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
                        LiquidKeyAudioEngine.playKeyFeedback(this@MainDialerActivity, prefs, numStr.first())
                        if (dialedDigits.length < MAX_DIAL_LENGTH) {
                            dialedDigits.append(numStr)
                            if ((numStr == "#" || numStr == "*") && handleSpecialDialCode(dialedDigits.toString())) dialedDigits.clear()
                            refreshDialDisplay()
                        }
                    }
                    val longPressChar = when (numStr) {
                        "0" -> "+"
                        "*" -> ","
                        "#" -> ";"
                        else -> null
                    }
                    if (longPressChar != null) {
                        contentDescription = when (numStr) {
                            "0" -> "0. Nhấn giữ để nhập dấu cộng"
                            "*" -> "Sao. Nhấn giữ để thêm khoảng nghỉ"
                            else -> "Thăng. Nhấn giữ để chờ xác nhận"
                        }
                        setOnLongClickListener {
                            triggerHaptic()
                            // Nghỉ và chờ chỉ có nghĩa khi đứng sau một số.
                            if (dialedDigits.length < MAX_DIAL_LENGTH && (numStr == "0" || dialedDigits.isNotEmpty())) {
                                dialedDigits.append(longPressChar)
                                refreshDialDisplay()
                            }
                            true
                        }
                    } else if (numStr == "1") {
                        setOnLongClickListener {
                            triggerHaptic()
                            callVoicemail()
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
                                    repo.placeCall(entry.normalizedNumber)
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
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 22.5f)
                    typeface = Typeface.create("sans-serif", Typeface.NORMAL)
                    setTextColor(palette.textPrimary)
                    gravity = Gravity.CENTER
                })
                val digitInt = numStr.toIntOrNull()
                val speedEntry = if (digitInt != null && digitInt in 2..9) prefs.getSpeedDial(digitInt) else null
                if (speedEntry != null) {
                    keyCard.addView(TextView(this).apply {
                        text = speedEntry.name.take(9)
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, 9f)
                        typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                        setTextColor(palette.accentEmerald)
                        gravity = Gravity.CENTER
                        maxLines = 1
                    })
                } else if (letters.isNotEmpty()) {
                    keyCard.addView(TextView(this).apply {
                        text = letters
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.2f)
                        letterSpacing = 0.09f
                        setTextColor(palette.textMuted)
                        gravity = Gravity.CENTER
                    })
                }
                rowView.addView(keyCard)
            }
            sheet.addView(rowView)
        }

        // Action Row inside Keypad Drawer (Matches Video Frame 00:01.000: [⌄] — [Gọi] — [⌫])
        val actionRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(52f)
            ).apply { topMargin = dp(2f) }
        }

        val btnCollapse = LinearLayout(this).apply {
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f).apply { marginEnd = gap }
            background = UnifiedGlassTokens.glassCard(palette, d, radiusDp = 18f)
            addView(vecIcon(R.drawable.ic_chevron_down, 22f, palette.textPrimary))
            setOnClickListener {
                triggerHaptic()
                setKeypadOpen(false, animate = true)
            }
        }
        UnifiedGlassTokens.attachSpringPress(btnCollapse)

        fun placeFromKeypad(slot: Int?) {
            triggerHaptic()
            if (dialedDigits.isEmpty()) {
                val lastNum = cachedRecentCalls.firstOrNull()?.number
                if (!lastNum.isNullOrEmpty()) {
                    dialedDigits.append(lastNum)
                    refreshDialDisplay()
                }
            } else if (repo.placeCall(dialedDigits.toString(), slot)) {
                // Đã gọi thì dọn ô nhập như app gốc; bấm Gọi khi ô trống sẽ hiện lại số vừa gọi.
                dialedDigits.clear()
                refreshDialDisplay()
            }
        }
        val callLabelTv = TextView(this).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(Color.WHITE)
        }
        val callHintTv = TextView(this).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
            setTextColor(Color.argb(215, 255, 255, 255))
            gravity = Gravity.CENTER
        }
        keypadCallLabelTv = callLabelTv
        keypadCallHintTv = callHintTv
        val btnCall = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1.9f).apply { marginEnd = gap }
            background = UnifiedGlassTokens.luminousActionButton(
                palette.accentEmerald, palette.accentEmeraldDeep, d, radiusDp = 26f
            )
            elevation = dpf(6f)
            contentDescription = "Gọi"
            val labelRow = LinearLayout(this@MainDialerActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
                addView(vecIcon(R.drawable.ic_phone_filled, 19f, Color.WHITE).apply {
                    (layoutParams as LinearLayout.LayoutParams).marginEnd = dp(7f)
                })
                addView(callLabelTv)
            }
            addView(labelRow)
            addView(callHintTv)
            setOnClickListener { placeFromKeypad(null) }
            setOnLongClickListener {
                if (simCount < 2) return@setOnLongClickListener false
                placeFromKeypad(if (repo.resolveSmartSimSlot(DialCodes.withoutPostDial(dialedDigits.toString())) == 0) 1 else 0)
                true
            }
        }
        UnifiedGlassTokens.attachSpringPress(btnCall)
        updateKeypadCallLabels()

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

        actionRow.addView(btnCollapse)
        actionRow.addView(btnCall)
        actionRow.addView(btnBackspace)
        sheet.addView(actionRow)

        refreshDialDisplay()
        return sheet
    }

    /**
     * Có số điện thoại trong khay nhớ không. Trả về số, chuỗi rỗng nếu biết là có số nhưng chưa đọc,
     * hoặc null nếu không có. Từ Android 12 đọc nội dung sẽ làm máy hiện thông báo "đã dán", nên chỉ
     * xem phần mô tả và để dành việc đọc cho lúc người dùng chạm.
     */
    private fun getClipboardPhoneNumber(): String? = try {
        val desc = (getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager)?.primaryClipDescription
        when {
            desc == null || !desc.hasMimeType("text/*") -> null
            Build.VERSION.SDK_INT < Build.VERSION_CODES.S -> readClipboardNumber()
            desc.classificationStatus == android.content.ClipDescription.CLASSIFICATION_COMPLETE &&
                desc.getConfidenceScore(android.view.textclassifier.TextClassifier.TYPE_PHONE) >= 0.4f &&
                System.currentTimeMillis() - desc.timestamp < 10L * 60L * 1000L -> ""
            else -> null
        }
    } catch (_: Throwable) {
        null
    }

    private fun readClipboardNumber(): String? = try {
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        val digits = cm?.primaryClip?.getItemAt(0)?.text?.toString()?.trim()?.filter { it.isDigit() || it == '+' }
        digits?.takeIf { it.length in 8..15 }
    } catch (_: Throwable) {
        null
    }

    @SuppressLint("MissingPermission")
    private fun callVoicemail() {
        try {
            val telecom = getSystemService(Context.TELECOM_SERVICE) as? TelecomManager
            val handle = repo.getSimPhoneAccounts().getOrNull(prefs.preferredSimSlot)
            if (telecom?.getVoiceMailNumber(handle).isNullOrBlank()) {
                Toast.makeText(this, "SIM này chưa có hộp thư thoại", Toast.LENGTH_SHORT).show()
                return
            }
            val extras = Bundle()
            if (handle != null) extras.putParcelable(TelecomManager.EXTRA_PHONE_ACCOUNT_HANDLE, handle)
            telecom?.placeCall(Uri.fromParts("voicemail", "", null), extras)
        } catch (_: Throwable) {
            Toast.makeText(this, "Không gọi được hộp thư thoại", Toast.LENGTH_SHORT).show()
        }
    }

    private fun t9Of(text: String): String = notesT9Cache.getOrPut(text) { VietnameseT9Matcher.nameToT9Digits(text) }

    private fun applyRecentCallsFilter() {
        val q = VietnameseT9Matcher.stripVietnameseAccents(recentSearchQuery.trim())
        val dialFilter = if (isKeypadOpen) dialedDigits.toString().trim() else ""

        val notes = if (dialFilter.isEmpty()) emptyMap() else prefs.getAllCallNotes()
        val filtered = cachedRecentCalls.filter { item ->
            val passesTab = when (recentFilterIndex) {
                1 -> item.callType == CallLog.Calls.MISSED_TYPE
                2 -> item.callType == CallLog.Calls.BLOCKED_TYPE ||
                    item.assessment.trustLevel == CallerTrustLevel.SCAM_BLOCKED ||
                    item.assessment.trustLevel == CallerTrustLevel.SUSPICIOUS_ANNOY
                else -> true
            }
            val passesSearch = if (q.isEmpty()) true else {
                val nameClean = VietnameseT9Matcher.stripVietnameseAccents(item.cachedName ?: "")
                nameClean.contains(q) || item.assessment.normalizedNumber.contains(q)
            }
            val passesT9Dial = if (dialFilter.isEmpty()) true else {
                val t9Name = item.cachedName?.let { t9Of(it) } ?: ""
                val noteStr = notes[item.assessment.normalizedNumber].orEmpty()
                val t9Note = if (noteStr.isNotEmpty()) t9Of(noteStr) else ""
                VietnameseT9Matcher.matches(dialFilter, item.assessment.normalizedNumber, t9Name) ||
                    (t9Note.isNotEmpty() && VietnameseT9Matcher.matches(dialFilter, "", t9Note))
            }
            passesTab && passesSearch && passesT9Dial
        }
        val grouped = CallLogGrouper.groupConsecutive(filtered, enabled = prefs.groupConsecutiveCalls)
        callLogAdapter?.submitList(grouped, palette)
        recentEmptyTv?.visibility = if (grouped.isEmpty()) View.VISIBLE else View.GONE
    }

    private fun showCallActionsSheet(group: GroupedRecentCall, anchorView: View? = null) {
        val item = group.primary
        val norm = item.assessment.normalizedNumber
        val savedNote = if (norm.isNotEmpty()) prefs.getCallNote(norm) else ""
        val rememberedSim = if (norm.isNotEmpty()) prefs.getContactSimSlot(norm) else null
        val subtitle = buildString {
            append(item.assessment.displayNumber)
            append(" · ")
            append(item.assessment.carrierName)
            if (group.count > 1) append(" (${group.count})")
            if (savedNote.isNotEmpty()) append(" · $savedNote")
        }

        val simAccounts = repo.getSimPhoneAccounts()
        val displayTitle = item.cachedName ?: item.assessment.displayNumber
        // Contextual popup: short service/USSD numbers (900, *101#...) get a
        // lean menu — no Chat, Poster, note or reminder rows.
        val digitsOnly = norm.filter { it.isDigit() }
        val isServiceNumber = digitsOnly.length <= 5 || norm.startsWith("*") || norm.startsWith("#")
        val quickCallActions = listOf(
            FloatingGlassContextPopup.QuickAction(
                iconRes = R.drawable.ic_phone_outline,
                label = if (rememberedSim != null) "Gọi S${rememberedSim + 1}" else "Gọi",
                accentColor = palette.accentEmerald
            ) { repo.placeCall(item.number) },
            FloatingGlassContextPopup.QuickAction(
                iconRes = R.drawable.ic_copy_number,
                label = "Sao chép",
                accentColor = palette.accentCobalt
            ) { copyPhoneNumberToClipboard(item.number) },
            FloatingGlassContextPopup.QuickAction(
                iconRes = R.drawable.ic_sms_quick,
                label = "SMS",
                accentColor = palette.accentAmber
            ) { ZaloLauncher.openSmsComposer(this, item.number) },
            FloatingGlassContextPopup.QuickAction(
                iconRes = R.drawable.ic_chat_multi,
                label = "Chat",
                accentColor = palette.accentCobalt
            ) { showMultiMessengerSheet(displayTitle, item.number) }
        ).let { if (isServiceNumber) it.dropLast(1) else it }

        val menuRows = mutableListOf<FloatingGlassContextPopup.MenuRow>()
        if (simAccounts.size >= 2) {
            val altSlot = if ((rememberedSim ?: prefs.preferredSimSlot) == 0) 1 else 0
            menuRows.add(
                FloatingGlassContextPopup.MenuRow(
                    iconRes = R.drawable.ic_sim_card,
                    title = "Gọi bằng SIM ${altSlot + 1}",
                    accentColor = palette.accentCobalt
                ) { repo.placeCall(item.number, altSlot) }
            )
        }
        menuRows.add(
            FloatingGlassContextPopup.MenuRow(
                iconRes = R.drawable.ic_edit_pen,
                title = "Sửa số trước khi gọi"
            ) { openNumberInKeypadForEdit(item.number) }
        )
        if (!isServiceNumber && item.assessment.trustLevel != CallerTrustLevel.CONTACT) {
            menuRows.add(
                FloatingGlassContextPopup.MenuRow(
                    iconRes = R.drawable.ic_person_add,
                    title = "Lưu vào Danh bạ",
                    accentColor = palette.accentEmerald
                ) { showCreateContactSheet(prefillPhone = item.number) }
            )
        }
        menuRows.add(
            FloatingGlassContextPopup.MenuRow(
                iconRes = R.drawable.ic_history_detail,
                title = "Lịch sử cuộc gọi"
            ) { showNumberHistorySheet(displayTitle, item.number) }
        )
        if (norm.isNotEmpty() && RecordingStore.hasAnyFor(this, norm)) menuRows.add(
            FloatingGlassContextPopup.MenuRow(
                iconRes = R.drawable.ic_record_dot,
                title = "Bản ghi âm",
                accentColor = palette.accentCoral
            ) { RecordingUi.showRecordings(this, palette, "Bản ghi âm · $displayTitle", setOf(norm)) }
        )
        if (!isServiceNumber) menuRows.add(
            FloatingGlassContextPopup.MenuRow(
                iconRes = R.drawable.ic_alarm_callback,
                title = "Nhắc gọi lại",
                accentColor = palette.accentAmber
            ) { showCallBackReminderSheet(item.number, displayTitle) }
        )
        if (!isServiceNumber) menuRows.add(
            FloatingGlassContextPopup.MenuRow(
                iconRes = R.drawable.ic_call_note,
                title = if (savedNote.isNotEmpty()) "Sửa ghi chú" else "Thêm ghi chú"
            ) { showQuickNoteOrTagSheet(group) }
        )
        if (!isServiceNumber) menuRows.add(
            FloatingGlassContextPopup.MenuRow(
                iconRes = R.drawable.ic_poster_photo,
                title = "Contact Poster 3D",
                accentColor = palette.accentEmerald
            ) { showPosterOptionsSheet(norm, displayTitle) }
        )
        menuRows.add(
            FloatingGlassContextPopup.MenuRow(
                iconRes = R.drawable.ic_list_block,
                title = "Chặn số này",
                isDestructive = true
            ) {
                if (norm.isNotEmpty()) {
                    repo.blockNumber(norm, "Chặn từ Nhật ký")
                    rebuildShieldPageOnly()
                    refreshDataAsync()
                    // Undo window instead of a dead-end toast.
                    val undoDialog = android.app.AlertDialog.Builder(this)
                        .setMessage("Đã chặn $displayTitle")
                        .setPositiveButton("Hoàn tác") { _, _ ->
                            repo.unblockNumber(norm)
                            rebuildShieldPageOnly()
                            refreshDataAsync()
                        }
                        .setNegativeButton("Đóng", null)
                        .show()
                    android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(
                        { if (!isDestroyed && undoDialog.isShowing) undoDialog.dismiss() }, 6000L
                    )
                }
            }
        )

        FloatingGlassContextPopup.show(
            context = this,
            palette = palette,
            anchorView = anchorView,
            title = displayTitle,
            subtitle = subtitle,
            quickActions = quickCallActions,
            rows = menuRows
        )
    }


    // =========================================================================
    // TAB 1: 120Hz RECYCLERVIEW CONTACTS
    // =========================================================================
    private fun buildContactsScreen(): View {
        val d = resources.displayMetrics.density
        val wrapper = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16f), dp(2f), dp(16f), 0)
        }

        val contactsHeader = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        contactsHeader.addView(TextView(this).apply {
            text = "Danh bạ"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 26f)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(palette.textPrimary)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        })
        val btnCleanContacts = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(dp(36f), dp(36f)).apply { marginEnd = dp(8f) }
            background = UnifiedGlassTokens.glassCard(palette, d, radiusDp = 18f)
            contentDescription = "Công cụ tối ưu danh bạ"
            addView(vecIcon(R.drawable.ic_tools_clean, 17f, palette.accentAmber), FrameLayout.LayoutParams(dp(17f), dp(17f), Gravity.CENTER))
            setOnClickListener {
                triggerHaptic()
                showContactMaintenanceSheet()
            }
        }
        val btnNewContact = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(dp(36f), dp(36f))
            background = UnifiedGlassTokens.glassCard(palette, d, radiusDp = 18f, tintColor = palette.accentEmerald, tintStrength = 0.24f)
            addView(vecIcon(R.drawable.ic_plus, 17f, palette.accentEmerald), FrameLayout.LayoutParams(dp(17f), dp(17f), Gravity.CENTER))
            setOnClickListener {
                triggerHaptic()
                showCreateContactSheet()
            }
        }
        UnifiedGlassTokens.attachSpringPress(btnCleanContacts)
        UnifiedGlassTokens.attachSpringPress(btnNewContact)
        contactsHeader.addView(btnCleanContacts)
        contactsHeader.addView(btnNewContact)
        wrapper.addView(contactsHeader)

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
            setText(contactsSearchQuery)
            setHintTextColor(palette.textMuted)
            setTextColor(palette.textPrimary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
            background = null
            setSingleLine(true)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f)
        }
        searchRow.addView(searchBox)

        val host = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
        }
        val rv = RecyclerView(this).apply {
            layoutManager = LinearLayoutManager(this@MainDialerActivity)
            isVerticalScrollBarEnabled = false
            itemAnimator = null
            clipToPadding = false
            setPadding(0, dp(62f), dp(20f), dp(24f))
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        }
        val adapter = ContactsAdapter(
            context = this,
            palette = palette,
            onTapCall = { c ->
                triggerHaptic()
                repo.placeCall(c.normalizedNumber)
            },
            onLongPressActions = { c, anchor ->
                triggerHaptic()
                showContactActionsSheet(c, anchor)
            },
            onOpenDetail = { c ->
                triggerHaptic()
                showContactDetail(c)
            }
        )
        rv.adapter = adapter
        contactsAdapter = adapter

        val indexView = AlphabetIndexView(this).apply {
            normalColor = palette.textSecondary
            activeColor = palette.accentEmerald
            visibility = View.GONE
            reduceMotion = UnifiedGlassTokens.reduceMotion
            layoutParams = FrameLayout.LayoutParams(dp(96f), FrameLayout.LayoutParams.MATCH_PARENT, Gravity.END).apply {
                topMargin = dp(62f) // nằm dưới ô tìm kiếm để không bị che chữ đầu
                bottomMargin = dp(104f)
            }
            onLabelSelected = { label ->
                val position = adapter.positionOfSection(label)
                val manager = rv.layoutManager as? LinearLayoutManager
                if (position >= 0 && manager != null) {
                    val goingDown = position > manager.findFirstVisibleItemPosition()
                    manager.scrollToPositionWithOffset(position, 0)
                    if (!UnifiedGlassTokens.reduceMotion) {
                        rv.animate().cancel()
                        rv.translationY = if (goingDown) dp(16f).toFloat() else -dp(16f).toFloat()
                        rv.alpha = 0.6f
                        rv.animate()
                            .translationY(0f)
                            .alpha(1f)
                            .setDuration(170L)
                            .setInterpolator(android.view.animation.DecelerateInterpolator())
                            .start()
                    }
                }
            }
        }
        adapter.onSectionsChanged = { labels -> indexView.labels = labels }

        val emptyTv = TextView(this).apply {
            text = "Không tìm thấy liên hệ phù hợp."
            setTextColor(palette.textSecondary)
            gravity = Gravity.CENTER
            visibility = View.GONE
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER
            )
        }
        contactsEmptyTv = emptyTv

        host.addView(rv)
        host.addView(indexView)
        host.addView(emptyTv)
        val contactsSearchHeader = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        contactsSearchHeader.addView(searchRow)
        attachQuickReturnHeader(host, contactsSearchHeader, rv) { contactsSearchQuery.isNotEmpty() }
        wrapper.addView(host)

        searchBox.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                contactsSearchQuery = s?.toString() ?: ""
                applyContactsFilter()
            }
        })

        applyContactsFilter()
        return wrapper
    }

    private fun showContactDetail(contact: ContactItem) {
        val numbers = (listOf(contact) + contact.extraNumbers).map { it.normalizedNumber }.toSet()
        val history = cachedRecentCalls.filter { it.assessment.normalizedNumber in numbers }
        ContactDetailDialog.show(
            activity = this,
            palette = palette,
            contact = contact,
            history = history,
            simCount = simCount,
            actions = ContactDetailActions(
                call = { number, slot ->
                    triggerHaptic()
                    if (slot == null) repo.placeCall(number) else repo.placeCall(number, slot)
                },
                sms = { number -> ZaloLauncher.openSmsComposer(this, number) },
                zalo = { number -> ZaloLauncher.openZaloChat(this, number) },
                toggleStar = {
                    runInBackground {
                        val ok = ContactMerger.allIds(contact).map {
                            ContactMaintenanceEngine.setContactStarred(this@MainDialerActivity, it, !contact.isStarred)
                        }.all { it }
                        runOnUiThread {
                            if (ok) refreshDataAsync()
                            else Toast.makeText(this@MainDialerActivity, "Chưa đổi được mục Yêu thích", Toast.LENGTH_SHORT).show()
                        }
                    }
                },
                edit = { showEditContactSheet(contact) },
                block = { number ->
                    repo.blockNumber(number, "Đã chặn thủ công")
                    Toast.makeText(this, "Đã chặn ${contact.name}", Toast.LENGTH_SHORT).show()
                    refreshDataAsync()
                },
                loadNote = { number -> prefs.getCallNote(number) },
                saveNote = { number, note -> prefs.saveCallNote(number, note) },
                bindPhoto = { view, uri -> bindThumbnail(view, uri) },
                recordings = if (numbers.any { RecordingStore.hasAnyFor(this, it) }) {
                    { RecordingUi.showRecordings(this, palette, "Bản ghi âm · ${contact.name}", numbers) }
                } else {
                    null
                }
            )
        )
    }

    private fun bindThumbnail(target: TextView, uri: String?) {
        if (uri.isNullOrEmpty()) return
        target.tag = uri
        val cached = thumbCache[uri]
        if (cached != null) {
            target.text = ""
            target.background = CircleBitmapDrawable(cached)
            return
        }
        runInBackground {
            val bitmap = try {
                contentResolver.openInputStream(android.net.Uri.parse(uri))?.use {
                    android.graphics.BitmapFactory.decodeStream(it)
                }
            } catch (_: Throwable) {
                null
            }
            if (bitmap != null) {
                runOnUiThread {
                    thumbCache[uri] = bitmap
                    if (target.tag == uri) {
                        target.text = ""
                        target.background = CircleBitmapDrawable(bitmap)
                    }
                }
            }
        }
    }

    /** Hàng liên hệ yêu thích: chạm để gọi, nhấn giữ để xem chi tiết. */
    private fun buildFavoritesStrip(): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(2f), 0, dp(8f))
        }
        val scroller = android.widget.HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            visibility = View.GONE
            addView(row)
        }
        favoritesStrip = row
        favoritesScroller = scroller
        refreshFavoritesStrip()
        return scroller
    }

    private fun refreshFavoritesStrip() {
        val row = favoritesStrip ?: return
        val favorites = ContactMerger.merge(cachedContacts).filter { it.isStarred }.take(12)
        favoritesScroller?.visibility = if (favorites.isEmpty()) View.GONE else View.VISIBLE
        row.removeAllViews()
        val d = resources.displayMetrics.density
        for (contact in favorites) {
            val avatar = TextView(this).apply {
                gravity = Gravity.CENTER
                text = contact.name.trim().firstOrNull()?.uppercase() ?: "?"
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 19f)
                typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                setTextColor(Color.WHITE)
                background = UnifiedGlassTokens.glassCard(
                    palette, d, radiusDp = 27f, tintColor = palette.accentAmber, tintStrength = 0.45f
                )
            }
            bindThumbnail(avatar, contact.photoUri)
            val item = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                contentDescription = "Gọi ${contact.name}. Nhấn giữ để xem chi tiết"
                addView(avatar, LinearLayout.LayoutParams(dp(54f), dp(54f)))
                addView(TextView(this@MainDialerActivity).apply {
                    text = contact.name
                    maxLines = 1
                    ellipsize = android.text.TextUtils.TruncateAt.END
                    gravity = Gravity.CENTER
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
                    setTextColor(palette.textPrimary)
                    setPadding(0, dp(5f), 0, 0)
                })
                setOnClickListener {
                    triggerHaptic()
                    repo.placeCall(contact.normalizedNumber)
                }
                setOnLongClickListener {
                    triggerHaptic()
                    showContactDetail(contact)
                    true
                }
            }
            UnifiedGlassTokens.attachSpringPress(item)
            row.addView(item, LinearLayout.LayoutParams(dp(68f), LinearLayout.LayoutParams.WRAP_CONTENT))
        }
    }

    /** Thẻ tổng quan mức bảo vệ ở đầu tab Khiên. */
    private fun buildShieldStatusCard(d: Float): View {
        val ring = ShieldRingView(this).apply {
            accentColor = palette.accentEmerald
            trackColor = if (palette.isDark) Color.argb(60, 255, 255, 255) else Color.argb(40, 0, 0, 0)
            textColor = palette.textPrimary
        }
        val title = TextView(this).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(palette.textPrimary)
        }
        val subtitle = TextView(this).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            setTextColor(palette.textSecondary)
            setPadding(0, dp(3f), 0, 0)
        }
        val button = TextView(this).apply {
            text = "Cấp quyền"
            gravity = Gravity.CENTER
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(palette.textPrimary)
            setPadding(dp(18f), 0, dp(18f), 0)
            background = UnifiedGlassTokens.glassCard(palette, d, radiusDp = 18f, tintColor = palette.accentAmber, tintStrength = 0.4f)
            setOnClickListener {
                triggerHaptic()
                switchToTab(3, animate = true)
            }
        }
        UnifiedGlassTokens.attachSpringPress(button)
        val texts = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(title)
            addView(subtitle)
            addView(button, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, dp(36f)).apply { topMargin = dp(10f) })
        }
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16f), dp(16f), dp(16f), dp(16f))
            background = UnifiedGlassTokens.glassCard(palette, d, radiusDp = 22f)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(10f) }
            addView(ring, LinearLayout.LayoutParams(dp(84f), dp(84f)).apply { marginEnd = dp(16f) })
            addView(texts, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        }
        shieldRing = ring
        shieldRingTitle = title
        shieldRingSubtitle = subtitle
        shieldRingButton = button
        refreshShieldStatusCard()
        return card
    }

    private fun refreshShieldStatusCard() {
        val ring = shieldRing ?: return
        val granted = buildColorOsPermissionGuardCard(resources.displayMetrics.density).first
        ring.granted = granted
        shieldRingTitle?.text = when {
            granted >= 4 -> "Bảo vệ đầy đủ"
            granted >= 2 -> "Gần đủ bảo vệ"
            else -> "Chưa đủ bảo vệ"
        }
        shieldRingSubtitle?.text = if (granted >= 4) "Đã cấp đủ 4 quyền" else "Còn thiếu ${4 - granted} quyền"
        shieldRingButton?.visibility = if (granted >= 4) View.GONE else View.VISIBLE
    }

    private fun buildRecentBlockedCard(d: Float): View {
        val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16f), dp(12f), dp(16f), dp(12f))
            background = UnifiedGlassTokens.glassCard(palette, d, radiusDp = 18f)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(8f) }
            addView(TextView(this@MainDialerActivity).apply {
                text = "Vừa chặn"
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                setTextColor(palette.textPrimary)
            })
            addView(list)
        }
        recentBlockedList = list
        refreshRecentBlockedCard()
        return card
    }

    private fun refreshRecentBlockedCard() {
        val list = recentBlockedList ?: return
        list.removeAllViews()
        val d = resources.displayMetrics.density
        val blocked = cachedRecentCalls
            .filter { it.assessment.trustLevel == CallerTrustLevel.SCAM_BLOCKED }
            .distinctBy { it.assessment.normalizedNumber }
            .take(3)
        if (blocked.isEmpty()) {
            list.addView(TextView(this).apply {
                text = "Chưa có cuộc gọi nào bị chặn gần đây"
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                setTextColor(palette.textSecondary)
                setPadding(0, dp(6f), 0, 0)
            })
            return
        }
        for (item in blocked) {
            val texts = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                addView(TextView(this@MainDialerActivity).apply {
                    text = item.assessment.displayNumber
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f)
                    setTextColor(palette.textPrimary)
                })
                addView(TextView(this@MainDialerActivity).apply {
                    text = item.assessment.categoryLabel
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                    setTextColor(palette.textSecondary)
                })
            }
            val unblock = TextView(this).apply {
                text = "Bỏ chặn"
                gravity = Gravity.CENTER
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                setTextColor(palette.accentEmerald)
                setPadding(dp(14f), 0, dp(14f), 0)
                background = UnifiedGlassTokens.glassCard(palette, d, radiusDp = 17f)
                setOnClickListener {
                    triggerHaptic()
                    val number = item.assessment.normalizedNumber
                    repo.unblockNumber(number)
                    Toast.makeText(this@MainDialerActivity, "Đã bỏ chặn ${item.assessment.displayNumber}", Toast.LENGTH_SHORT).show()
                    refreshDataAsync()
                }
            }
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, dp(8f), 0, 0)
                addView(texts, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                addView(unblock, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, dp(34f)))
            }
            list.addView(row)
        }
    }

    private fun applyContactsFilter() {
        val cleanQ = VietnameseT9Matcher.stripVietnameseAccents(contactsSearchQuery.trim())
        val filtered = if (cleanQ.isEmpty()) cachedContacts else cachedContacts.filter {
            VietnameseT9Matcher.stripVietnameseAccents(it.name).contains(cleanQ) ||
                it.normalizedNumber.contains(cleanQ)
        }
        contactsAdapter?.submitList(filtered, palette)
        contactsEmptyTv?.visibility = if (filtered.isEmpty()) View.VISIBLE else View.GONE
    }

    // =========================================================================
    // TAB 2: "KHIÊN AI BẢO VỆ" & ICON / GLASS STUDIO
    // =========================================================================
    private fun buildShieldAndGesturesScreen(): View {
        val d = resources.displayMetrics.density
        val scroll = ScrollView(this).apply {
            setPadding(0, 0, 0, dp(12f))
            isVerticalScrollBarEnabled = false
        }
        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16f), dp(2f), dp(16f), 0)
        }
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }

        val heroRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(4f), 0, dp(12f))
        }
        heroRow.addView(ImageView(this).apply {
            setImageResource(R.drawable.img_shield_hero_3d)
            scaleType = ImageView.ScaleType.FIT_CENTER
            layoutParams = LinearLayout.LayoutParams(dp(46f), dp(46f)).apply { marginEnd = dp(12f) }
        })
        val titleStack = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        titleStack.addView(TextView(this).apply {
            text = "Khiên AI bảo vệ"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 22f)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(palette.textPrimary)
        })
        val subTv = TextView(this).apply {
            text = if (prefs.shieldEnabled) "Đang hoạt động · Bảo vệ 24/7" else "Đang tạm tắt · Chạm công tắc để kích hoạt"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            setTextColor(palette.accentEmerald)
        }
        shieldSubtitleTv = subTv
        titleStack.addView(subTv)
        heroRow.addView(titleStack)
        page.addView(heroRow)
        page.addView(scroll, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))

        // Trang Cài đặt: cùng phong cách kính, ô tìm kiếm cuộn kiểu chung.
        val settingsPage = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16f), dp(2f), dp(16f), 0)
        }
        settingsPage.addView(TextView(this).apply {
            text = "Cài đặt"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 30f)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(palette.textPrimary)
            setPadding(0, dp(4f), 0, dp(8f))
        })
        val settingsScroll = ScrollView(this).apply {
            setPadding(0, 0, 0, dp(12f))
            isVerticalScrollBarEnabled = false
        }
        val settingsCol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val settingsHost = FrameLayout(this)
        settingsHost.addView(
            settingsScroll,
            FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
        )
        settingsPage.addView(settingsHost, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        val settingsSaved = HashMap<View, Int>()
        attachQuickReturnHeader(settingsHost, buildSettingsSearchBox(settingsCol, d, settingsSaved), settingsScroll) {
            settingsSaved.isNotEmpty()
        }
        settingsScroll.addView(settingsCol)
        builtSettingsPage = settingsPage

        val statsCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16f), dp(13f), dp(16f), dp(13f))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(12f) }
            background = UnifiedGlassTokens.glassCard(
                palette, d, radiusDp = 18f, tintColor = palette.accentEmerald, tintStrength = 0.16f
            )
        }
        statsCard.addView(TextView(this).apply {
            text = "Đã chặn tự động:"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setTextColor(palette.textSecondary)
        })
        val tvStats = TextView(this).apply {
            text = "${prefs.blockedSpamCount} cuộc gọi rác  ·  ${prefs.blockedScamCount} số lừa đảo"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 17.5f)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(palette.textPrimary)
            setPadding(0, dp(4f), 0, 0)
        }
        shieldStatsTv = tvStats
        statsCard.addView(tvStats)

        val weeklyChart = ShieldWeeklyChartView(this, palette).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(76f)
            ).apply { topMargin = dp(10f) }
            setStats(prefs.getLast7DaysStats())
        }
        shieldWeeklyChart = weeklyChart
        statsCard.addView(weeklyChart)
        col.addView(buildShieldStatusCard(d))
        col.addView(statsCard)
        col.addView(buildRecentBlockedCard(d))

        col.addView(buildGlassToggleCard(
            iconRes = R.drawable.ic_shield_check,
            title = "Tự động chặn số lừa đảo",
            subtitle = "Phân tích offline <5ms và chặn trước khi đổ chuông",
            checked = prefs.shieldEnabled
        ) {
            prefs.shieldEnabled = it
            updateDynamicCapsuleStatus()
            refreshShieldStats()
        })

        col.addView(buildGlassToggleCard(
            iconRes = R.drawable.ic_status_verified,
            title = "Nhận diện cuộc gọi shipper / ngân hàng",
            subtitle = "Hiển thị nhãn xanh xác minh cho 46+ đơn vị uy tín VN",
            checked = prefs.verifiedUtilityIdEnabled
        ) {
            prefs.verifiedUtilityIdEnabled = it
            refreshDataAsync()
        })

        col.addView(buildGlassToggleCard(
            iconRes = R.drawable.ic_tag_label,
            title = "Gắn nhãn cuộc gọi sau kết thúc",
            subtitle = "Hiện thẻ kính nổi gắn nhãn 1 chạm cho số lạ",
            checked = prefs.postCallTagEnabled
        ) { prefs.postCallTagEnabled = it })

        col.addView(buildGlassToggleCard(
            iconRes = R.drawable.ic_sync_system,
            title = "Đồng bộ danh sách chặn hệ thống",
            subtitle = "Liên kết 2 chiều với kho số chặn gốc của máy ColorOS",
            checked = prefs.autoSyncSystemBlocked
        ) { prefs.autoSyncSystemBlocked = it })

        val prefixCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14f), dp(12f), dp(14f), dp(12f))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(10f) }
            background = UnifiedGlassTokens.glassCard(palette, d, radiusDp = 16f)
        }
        prefixCard.addView(TextView(this).apply {
            text = "Đầu số tự chặn"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(palette.textPrimary)
        })
        val tvPrefixes = TextView(this).apply {
            text = prefs.getBlockedPrefixes().sorted().joinToString("  ·  ") { "$it*" }.ifEmpty { "Chưa có đầu số nào" }
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            setTextColor(palette.textSecondary)
            setPadding(0, dp(4f), 0, dp(10f))
        }
        val prefixBtnRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(40f)
            )
        }
        val btnAddPrefix = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f).apply { marginEnd = dp(8f) }
            background = UnifiedGlassTokens.glassCard(palette, d, radiusDp = 14f, tintColor = palette.accentEmerald, tintStrength = 0.18f)
            addView(vecIcon(R.drawable.ic_plus, 14f, palette.accentEmerald).apply {
                (layoutParams as LinearLayout.LayoutParams).marginEnd = dp(6f)
            })
            addView(TextView(this@MainDialerActivity).apply {
                text = "Thêm dải đầu số"
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                setTextColor(palette.accentEmerald)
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
                    tvPrefixes.text = prefs.getBlockedPrefixes().sorted().joinToString("  ·  ") { "$it*" }
                }
            }
        }
        val btnRemovePrefix = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f)
            background = UnifiedGlassTokens.glassCard(palette, d, radiusDp = 14f, tintColor = palette.accentCoral, tintStrength = 0.15f)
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
                    tvPrefixes.text = prefs.getBlockedPrefixes().sorted().joinToString("  ·  ") { "$it*" }.ifEmpty { "Chưa có đầu số nào" }
                }
            }
        }
        UnifiedGlassTokens.attachSpringPress(btnAddPrefix)
        UnifiedGlassTokens.attachSpringPress(btnRemovePrefix)
        prefixBtnRow.addView(btnAddPrefix)
        prefixBtnRow.addView(btnRemovePrefix)
        prefixCard.addView(tvPrefixes)
        prefixCard.addView(prefixBtnRow)
        col.addView(prefixCard)

        val (permGrantedCount, permCardView) = buildColorOsPermissionGuardCard(d)
        if (permGrantedCount < 4 && !permHintShown) {
            expandedAccordions.add("coloros_perms")
            permHintShown = true
        }
        val permHolder = FrameLayout(this).apply { addView(permCardView) }
        permCardHolder = permHolder
        settingsCol.addView(buildRecordingSettings())

        val permAccordion = buildAccordionCard(
            key = "coloros_perms",
            iconRes = R.drawable.ic_check_circle,
            title = "Quyền hệ thống ColorOS 17",
            badgeText = "$permGrantedCount/4 đã cấp",
            badgeColor = if (permGrantedCount == 4) palette.accentEmerald else palette.accentAmber,
            onBadgeReady = { permBadgeTv = it }
        ) { content ->
            content.addView(permHolder)
        }
        if (permGrantedCount < 4) settingsCol.addView(permAccordion)

        settingsCol.addView(buildAccordionCard(
            key = "v40_breakthroughs",
            iconRes = R.drawable.ic_chart_shield,
            title = "Cuộc gọi & riêng tư",
            badgeText = "Tùy chỉnh",
            badgeColor = palette.accentEmerald
        ) { content ->
            content.addView(buildGlassToggleCard(
                iconRes = R.drawable.ic_phone_filled,
                title = "Vuốt ngang Nhật ký (Tùy chỉnh 10 chức năng)",
                subtitle = "Phải (→): ${prefs.swipeRightAction.title}  ·  Trái (←): ${prefs.swipeLeftAction.title}",
                checked = prefs.swipeActionsEnabled
            ) { prefs.swipeActionsEnabled = it })

            val swipePickRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(10f) }
            }

            val btnPickRight = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(12f), dp(9f), dp(12f), dp(9f))
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(8f) }
                background = UnifiedGlassTokens.glassCard(palette, d, radiusDp = 14f, tintColor = palette.accentEmerald, tintStrength = 0.16f)
                addView(TextView(this@MainDialerActivity).apply {
                    text = "Vuốt phải (→)"
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
                    setTextColor(palette.textSecondary)
                })
                addView(TextView(this@MainDialerActivity).apply {
                    text = "${prefs.swipeRightAction.title} ▾"
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                    typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                    setTextColor(palette.accentEmerald)
                    maxLines = 1
                    setPadding(0, dp(2f), 0, 0)
                })
                setOnClickListener {
                    triggerHaptic()
                    showSwipeActionPickerSheet(isRightDirection = true)
                }
            }

            val btnPickLeft = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(12f), dp(9f), dp(12f), dp(9f))
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                background = UnifiedGlassTokens.glassCard(palette, d, radiusDp = 14f, tintColor = palette.accentCobalt, tintStrength = 0.16f)
                addView(TextView(this@MainDialerActivity).apply {
                    text = "Vuốt trái (←)"
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
                    setTextColor(palette.textSecondary)
                })
                addView(TextView(this@MainDialerActivity).apply {
                    text = "${prefs.swipeLeftAction.title} ▾"
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                    typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                    setTextColor(palette.accentCobalt)
                    maxLines = 1
                    setPadding(0, dp(2f), 0, 0)
                })
                setOnClickListener {
                    triggerHaptic()
                    showSwipeActionPickerSheet(isRightDirection = false)
                }
            }

            UnifiedGlassTokens.attachSpringPress(btnPickRight)
            UnifiedGlassTokens.attachSpringPress(btnPickLeft)
            swipePickRow.addView(btnPickRight)
            swipePickRow.addView(btnPickLeft)
            content.addView(swipePickRow)

            content.addView(buildGlassToggleCard(
                iconRes = R.drawable.ic_sim_card,
                title = "Ghi nhớ SIM thông minh theo liên hệ",
                subtitle = "Tự chọn đúng SIM 1 / SIM 2 đã dùng cho từng người",
                checked = prefs.smartDualSimMemory
            ) { prefs.smartDualSimMemory = it })

            content.addView(buildGlassToggleCard(
                iconRes = R.drawable.ic_poster_photo,
                title = "Contact Poster 3D & Nghiêng thị sai 120Hz",
                subtitle = "Hiệu ứng chiều sâu 3D theo cảm biến nghiêng khi có cuộc gọi",
                checked = prefs.gyroParallaxEnabled
            ) { prefs.gyroParallaxEnabled = it })

            content.addView(buildGlassToggleCard(
                iconRes = R.drawable.ic_flash_vip,
                title = "Đèn Flash LED thông minh cho VIP",
                subtitle = "Chỉ nháy đèn khi Danh bạ/Xác minh gọi lúc máy Im lặng",
                checked = prefs.vipFlashOnSilent
            ) { prefs.vipFlashOnSilent = it })

            content.addView(buildGlassToggleCard(
                iconRes = R.drawable.ic_drive_car,
                title = "Chế độ Lái xe rảnh tay (Bluetooth)",
                subtitle = "Tự động nghe máy sau 4s cho Danh bạ khi đeo tai nghe / kết nối ô tô",
                checked = prefs.handsFreeDriveMode
            ) { prefs.handsFreeDriveMode = it })

            content.addView(buildGlassToggleCard(
                iconRes = R.drawable.ic_minimize_pip,
                title = "Thẻ cuộc gọi nổi gọn (Heads-Up Banner)",
                subtitle = "Hiện thẻ kính nhỏ cạnh trên khi đang dùng app khác",
                checked = prefs.headsUpIncomingBannerEnabled
            ) { prefs.headsUpIncomingBannerEnabled = it })

            content.addView(buildGlassToggleCard(
                iconRes = R.drawable.ic_lock_privacy,
                title = "Chế độ Riêng tư Màn hình khóa",
                subtitle = "Ẩn tên & số người gọi khi máy đang khóa màn hình",
                checked = prefs.lockScreenPrivacyMask
            ) { prefs.lockScreenPrivacyMask = it })

            content.addView(buildGlassToggleCard(
                iconRes = R.drawable.ic_redial_loop,
                title = "Gợi ý Gọi lại tự động khi máy bận",
                subtitle = "Hiện nút gọi lại 3 lần (mỗi 15s) nếu cuộc gọi đi bị bận",
                checked = prefs.autoRedialEnabled
            ) { prefs.autoRedialEnabled = it })

            val vipAndAuditRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    dp(42f)
                ).apply { topMargin = dp(2f) }
            }
            val btnVipList = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f).apply { marginEnd = dp(8f) }
                background = UnifiedGlassTokens.glassCard(palette, d, radiusDp = 14f, tintColor = palette.accentAmber, tintStrength = 0.20f)
                addView(vecIcon(R.drawable.ic_vip_crown, 15f, palette.accentAmber).apply {
                    (layoutParams as LinearLayout.LayoutParams).marginEnd = dp(6f)
                })
                addView(TextView(this@MainDialerActivity).apply {
                    text = "VIP vượt rào (${prefs.getVipWhitelist().size})"
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                    typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                    setTextColor(palette.accentAmber)
                })
                setOnClickListener { showVipWhitelistManagerSheet() }
            }
            val btnAuditLog = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f)
                background = UnifiedGlassTokens.glassCard(palette, d, radiusDp = 14f, tintColor = palette.accentCobalt, tintStrength = 0.20f)
                addView(vecIcon(R.drawable.ic_audit_log, 15f, palette.accentCobalt).apply {
                    (layoutParams as LinearLayout.LayoutParams).marginEnd = dp(6f)
                })
                addView(TextView(this@MainDialerActivity).apply {
                    text = "Nhật ký Khiên (${prefs.getShieldAuditLog().size})"
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                    typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                    setTextColor(palette.accentCobalt)
                })
                setOnClickListener { showShieldAuditLogSheet() }
            }
            UnifiedGlassTokens.attachSpringPress(btnVipList)
            UnifiedGlassTokens.attachSpringPress(btnAuditLog)
            vipAndAuditRow.addView(btnVipList)
            vipAndAuditRow.addView(btnAuditLog)
            content.addView(vipAndAuditRow)
        })

        settingsCol.addView(buildAccordionCard(
            key = "gestures_7",
            iconRes = R.drawable.ic_gesture_flip,
            title = "7 Cử chỉ cảm biến thông minh",
            badgeText = "120Hz",
            badgeColor = palette.accentEmerald
        ) { content ->
            content.addView(buildGlassToggleCard(
                iconRes = R.drawable.ic_gesture_flip,
                title = "Lật úp tắt tiếng chuông",
                subtitle = "Úp mặt điện thoại xuống bàn để tắt chuông & rung",
                checked = prefs.gestureFlipToSilence
            ) { prefs.gestureFlipToSilence = it })

            content.addView(buildGlassToggleCard(
                iconRes = R.drawable.ic_gesture_ear,
                title = "Đưa lên tai tự động bắt máy",
                subtitle = "Tự động nhận cuộc gọi khi đưa máy lên tai",
                checked = prefs.gestureRaiseToAnswer
            ) { prefs.gestureRaiseToAnswer = it })

            content.addView(buildGlassToggleCard(
                iconRes = R.drawable.ic_gesture_pickup,
                title = "Cầm lên giảm âm lượng chuông",
                subtitle = "Giảm âm lượng chuông ngay khi nhấc máy khỏi bàn",
                checked = prefs.gesturePickupReduceRing
            ) { prefs.gesturePickupReduceRing = it })

            content.addView(buildGlassToggleCard(
                iconRes = R.drawable.ic_call_auto_speaker,
                title = "Tự động loa ngoài khi đặt bàn",
                subtitle = "Đặt máy phẳng tự bật loa ngoài, áp tai về loa thoại",
                checked = prefs.gestureSmartSpeakerFlat
            ) { prefs.gestureSmartSpeakerFlat = it })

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

        col.addView(buildAccordionCard(
            key = "shield_profiles",
            iconRes = R.drawable.ic_clock_schedule,
            title = "Hồ sơ Khiên & Hẹn giờ tự động",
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
                                tintColor = if (active) palette.accentEmerald else null,
                                tintStrength = 0.26f
                            )
                        }
                    }
                }
                val active = prof == prefs.shieldProfile
                card.background = UnifiedGlassTokens.glassCard(
                    palette, d, radiusDp = 14f,
                    tintColor = if (active) palette.accentEmerald else null,
                    tintStrength = 0.26f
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
                subtitle = "Từ chối cuộc gọi nháy máy lừa đảo từ nước ngoài",
                checked = prefs.blockInternationalWangiri
            ) { prefs.blockInternationalWangiri = it })

            content.addView(buildGlassToggleCard(
                iconRes = R.drawable.ic_phone_outline,
                title = "Gọi lặp 2 lần vượt rào",
                subtitle = "Cho đổ chuông nếu số lạ gọi lại trong 3 phút",
                checked = prefs.emergencyRepeatBypass
            ) { prefs.emergencyRepeatBypass = it })

            content.addView(buildGlassToggleCard(
                iconRes = R.drawable.ic_clock_schedule,
                title = "Hẹn giờ Khiên AI tự động",
                subtitle = "Tự bật Tập trung khung ${ShieldScheduleEvaluator.formatWindowLabel(prefs.getScheduleConfig())}",
                checked = prefs.shieldScheduleEnabled
            ) {
                prefs.shieldScheduleEnabled = it
                updateDynamicCapsuleStatus()
            })

            content.addView(buildGlassToggleCard(
                iconRes = R.drawable.ic_clock_schedule,
                title = "Gồm khung giờ nghỉ trưa (12:00–13:30)",
                subtitle = "Tự lọc số lạ buổi trưa, vẫn giữ Gọi lặp 2 lần",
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
                )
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
        })

        settingsCol.addView(buildAccordionCard(
            key = "smart_utilities",
            iconRes = R.drawable.ic_speed_dial,
            title = "Tiện ích thông minh & Quay số nhanh",
            badgeText = "${prefs.getAllSpeedDials().size}/8 phím",
            badgeColor = palette.accentEmerald
        ) { content ->
            content.addView(buildGlassToggleCard(
                iconRes = R.drawable.ic_headset_voice,
                title = "Đọc tên người gọi & cảnh báo spam",
                subtitle = "Đọc giọng tiếng Việt khi có cuộc gọi đến",
                checked = prefs.announceCallerVoice
            ) { prefs.announceCallerVoice = it })

            content.addView(buildGlassToggleCard(
                iconRes = R.drawable.ic_headset_voice,
                title = "Chỉ đọc khi đeo tai nghe / Bluetooth",
                subtitle = "Giữ riêng tư, chỉ phát qua tai nghe khi lái xe",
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
                subtitle = "Hiển thị sóng âm & bộ đếm giờ khi thoát ra app khác",
                checked = prefs.floatingMiniCapsuleEnabled
            ) { prefs.floatingMiniCapsuleEnabled = it })

            content.addView(buildGlassToggleCard(
                iconRes = R.drawable.ic_group_calls,
                title = "Gom nhóm cuộc gọi liên tiếp",
                subtitle = "Gộp các cuộc gọi nối tiếp cùng 1 số thành 1 thẻ gọn",
                checked = prefs.groupConsecutiveCalls
            ) {
                prefs.groupConsecutiveCalls = it
                applyRecentCallsFilter()
            })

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
                    text = "Quản lý Quay số nhanh phím 2–9 (${prefs.getAllSpeedDials().size}/8)"
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                    typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                    setTextColor(palette.accentEmerald)
                })
                setOnClickListener { showSpeedDialManagerSheet() }
            }
            content.addView(btnSpeedDial)
        })

        val activeDb = CommunitySpamDbManager.getActiveDb(this)
        val blockedCountNow = prefs.getBlockedNumbers().size
        col.addView(buildAccordionCard(
            key = "community_db",
            iconRes = R.drawable.ic_database_cloud,
            title = "Kho Spam GitHub & Số đã chặn",
            badgeText = "${activeDb.totalSpamRules} luật",
            badgeColor = palette.accentCobalt
        ) { content ->
            val tvDbStats = TextView(this).apply {
                text = "Kho v${activeDb.version} · ${activeDb.totalSpamRules} đầu số rác · ${activeDb.verifiedUtilities.size} đơn vị xác minh · $blockedCountNow số đã chặn"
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
                            tvSyncGithubLabel.text = "Đã đồng bộ v${db.version} (${db.totalSpamRules} rác / ${db.verifiedUtilities.size} xác minh)"
                            tvDbStats.text = "Kho v${db.version} · ${db.totalSpamRules} đầu số rác · ${db.verifiedUtilities.size} đơn vị xác minh · ${prefs.getBlockedNumbers().size} số đã chặn"
                            refreshDataAsync()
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

            content.addView(buildGlassToggleCard(
                iconRes = R.drawable.ic_clock_schedule,
                title = "Tự động cập nhật kho Spam hằng ngày",
                subtitle = "Tự nạp bản spam_db_vn.json mới mỗi 24h (GitHub 02:00)",
                checked = prefs.autoDailySpamSync
            ) { prefs.autoDailySpamSync = it })

            val urlAndFileRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    dp(40f)
                ).apply { bottomMargin = dp(8f) }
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
                    text = "Đồng bộ chặn máy"
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                    typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                    setTextColor(palette.accentEmerald)
                })
                setOnClickListener {
                    triggerHaptic()
                    runInBackground {
                        val report = SystemBlockedNumberSync.syncTwoWay(this@MainDialerActivity)
                        runOnUiThread {
                            Toast.makeText(this@MainDialerActivity, report.message, Toast.LENGTH_LONG).show()
                            rebuildShieldPageOnly()
                            refreshDataAsync()
                        }
                    }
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

        if (permGrantedCount == 4) settingsCol.addView(permAccordion)

        settingsCol.addView(buildAccordionCard(
            key = "glass_studio",
            iconRes = R.drawable.ic_sliders,
            title = "Biểu tượng App · Giao diện & Sao lưu",
            badgeText = prefs.glassThemeMode.label,
            badgeColor = palette.accentEmerald
        ) { content ->
            content.addView(buildAppearanceAndBackupCard(d))
        })

        scroll.addView(col)
        return page
    }

    // ---- cài đặt ghi âm cuộc gọi ------------------------------------------------------------

    private fun recordStatus(): Pair<String, Int> = when (CallRecorder.readiness(this)) {
        CallRecorder.Readiness.TWO_WAY -> "Hai chiều" to palette.accentEmerald
        CallRecorder.Readiness.MIC -> "Bằng mic" to palette.accentEmerald
        CallRecorder.Readiness.NEEDS_SETUP -> "Chưa bật" to palette.accentAmber
    }

    private fun refreshRecordBadge() {
        val tv = recordBadgeTv ?: return
        val (label, color) = recordStatus()
        tv.text = label
        tv.setTextColor(color)
    }

    private fun keepDaysLabel(days: Int): String = if (days <= 0) "Giữ mãi" else "Tự xóa sau $days ngày"

    private fun buildRecordingSettings(): View {
        val (badge, badgeColor) = recordStatus()
        return buildAccordionCard(
            key = "recording",
            iconRes = R.drawable.ic_record_dot,
            title = "Ghi âm cuộc gọi",
            badgeText = badge,
            badgeColor = badgeColor,
            onBadgeReady = { recordBadgeTv = it }
        ) { content ->
            content.addView(buildSettingsLink(R.drawable.ic_tools_clean, "Thiết lập ghi âm", "Quyền micro, trợ năng và ghi hai chiều bằng Shizuku") { _ ->
                RecordingUi.showSetup(this, palette) { refreshRecordBadge() }
            })
            content.addView(buildSettingsLink(R.drawable.ic_history_detail, "Nghe lại các bản ghi", "Nghe, chia sẻ, lưu ra máy hoặc xóa") { _ ->
                RecordingUi.showRecordings(this, palette)
            })
            content.addView(buildSettingsLink(R.drawable.ic_headset_voice, "Tự động ghi âm", prefs.autoRecordMode.title) { sub ->
                pickAutoRecordMode(sub)
            })
            content.addView(buildGlassToggleCard(
                iconRes = R.drawable.ic_call_speaker,
                title = "Tự bật loa ngoài khi ghi bằng mic",
                subtitle = "Để thu rõ tiếng người bên kia. Không áp dụng khi ghi hai chiều hoặc đang đeo tai nghe",
                checked = prefs.recordAutoSpeaker
            ) { prefs.recordAutoSpeaker = it })
            content.addView(buildSettingsLink(R.drawable.ic_trash_delete, "Thời gian giữ bản ghi", keepDaysLabel(prefs.recordKeepDays)) { sub ->
                val options = listOf(0, 30, 90, 180)
                LiquidGlassBottomSheet.showActions(
                    context = this,
                    palette = palette,
                    title = "Thời gian giữ bản ghi",
                    subtitle = "Bản ghi quá hạn sẽ bị xóa khỏi ứng dụng. Bản đã lưu ra máy không bị ảnh hưởng.",
                    actions = options.map { days ->
                        LiquidGlassBottomSheet.ActionRow(
                            iconRes = R.drawable.ic_clock_schedule,
                            title = keepDaysLabel(days) + if (days == prefs.recordKeepDays) " · đang chọn" else "",
                            accentColor = if (days == prefs.recordKeepDays) palette.accentEmerald else null
                        ) {
                            prefs.recordKeepDays = days
                            sub.text = keepDaysLabel(days)
                        }
                    }
                )
            })
        }
    }

    private fun pickAutoRecordMode(sub: TextView) {
        LiquidGlassBottomSheet.showActions(
            context = this,
            palette = palette,
            title = "Tự động ghi âm",
            subtitle = "Bắt đầu ghi ngay khi hai bên kết nối. Bấm ô “Ghi âm” trong cuộc gọi để dừng.",
            actions = AutoRecordMode.entries.map { mode ->
                LiquidGlassBottomSheet.ActionRow(
                    iconRes = R.drawable.ic_record_dot,
                    title = mode.title + if (mode == prefs.autoRecordMode) " · đang chọn" else "",
                    accentColor = if (mode == prefs.autoRecordMode) palette.accentEmerald else null
                ) {
                    val apply = {
                        prefs.autoRecordMode = mode
                        sub.text = mode.title
                        if (mode != AutoRecordMode.OFF && CallRecorder.readiness(this) == CallRecorder.Readiness.NEEDS_SETUP) {
                            RecordingUi.showSetup(this, palette) { refreshRecordBadge() }
                        }
                    }
                    if (mode == AutoRecordMode.OFF || prefs.recordConsentShown) {
                        apply()
                    } else {
                        RecordingUi.showConsent(this, palette) {
                            prefs.recordConsentShown = true
                            apply()
                        }
                    }
                }
            }
        )
    }

    /** Một dòng cài đặt chạm để mở; dòng phụ được truyền lại để cập nhật tại chỗ. */
    private fun buildSettingsLink(iconRes: Int, title: String, subtitle: String, onClick: (TextView) -> Unit): View {
        val d = resources.displayMetrics.density
        val sub = TextView(this).apply {
            text = subtitle
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            setTextColor(palette.textSecondary)
            setPadding(0, dp(2f), 0, 0)
        }
        val row = LinearLayout(this).apply {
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
                onClick(sub)
            }
        }
        row.addView(FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(dp(34f), dp(34f)).apply { marginEnd = dp(11f) }
            background = UnifiedGlassTokens.glassCard(palette, d, radiusDp = 11f, tintColor = palette.accentEmerald, tintStrength = 0.20f)
            addView(vecIcon(iconRes, 17f, palette.textPrimary), FrameLayout.LayoutParams(dp(17f), dp(17f), Gravity.CENTER))
        })
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(TextView(this).apply {
            text = title
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(palette.textPrimary)
        })
        col.addView(sub)
        row.addView(col, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        row.addView(vecIcon(R.drawable.ic_chevron_down, 16f, palette.textMuted).apply { rotation = -90f })
        UnifiedGlassTokens.attachSpringPress(row)
        return row
    }

    private fun buildAccordionCard(
        key: String,
        iconRes: Int,
        title: String,
        badgeText: String,
        badgeColor: Int,
        onBadgeReady: ((TextView) -> Unit)? = null,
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
            tag = "acc"
            background = UnifiedGlassTokens.glassCard(palette, d, radiusDp = 16f)
        }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(13f), dp(12f), dp(13f), dp(12f))
            contentDescription = "$title, $badgeText"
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
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(palette.textPrimary)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val tvBadge = TextView(this).apply {
            text = badgeText
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(badgeColor)
            setPadding(0, 0, dp(6f), 0)
        }
        onBadgeReady?.invoke(tvBadge)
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
            if (nowOpen) {
                expandedAccordions.add(key)
                UnifiedGlassTokens.springRevealView(body, slideFromY = -dp(8f).toFloat(), startScale = 0.98f)
            } else {
                expandedAccordions.remove(key)
                body.visibility = View.GONE
            }
            chevron.animate().rotation(if (nowOpen) 180f else 0f).setDuration(180L).start()
        }

        outer.addView(header)
        outer.addView(body)
        return outer
    }

    private fun foldForSearch(text: String): String {
        val decomposed = java.text.Normalizer.normalize(
            text.lowercase(java.util.Locale.ROOT),
            java.text.Normalizer.Form.NFD
        )
        return decomposed.replace(Regex("\\p{M}+"), "").replace('đ', 'd')
    }

    private fun collectViewText(v: View, out: StringBuilder) {
        if (v is TextView) out.append(v.text).append(' ')
        if (v is android.view.ViewGroup) {
            for (i in 0 until v.childCount) collectViewText(v.getChildAt(i), out)
        }
    }

    /** Lọc các thẻ cài đặt theo từ khóa (không phân biệt dấu); trả về số thẻ khớp. */
    private fun filterShieldSettings(col: LinearLayout, rawQuery: String, saved: HashMap<View, Int>): Int {
        val q = foldForSearch(rawQuery.trim())
        if (q.isEmpty()) {
            for ((v, vis) in saved) v.visibility = vis
            saved.clear()
            return 0
        }
        var hits = 0
        for (i in 0 until col.childCount) {
            val child = col.getChildAt(i)
            if (child.tag == "keep") continue
            if (!saved.containsKey(child)) saved[child] = child.visibility
            if (child.tag == "acc" && child is LinearLayout && child.childCount > 1) {
                val body = child.getChildAt(1)
                val sb = StringBuilder()
                collectViewText(child, sb)
                if (foldForSearch(sb.toString()).contains(q)) {
                    hits++
                    child.visibility = View.VISIBLE
                    if (!saved.containsKey(body)) saved[body] = body.visibility
                    body.visibility = View.VISIBLE
                } else {
                    child.visibility = View.GONE
                }
            } else {
                child.visibility = View.GONE
            }
        }
        return hits
    }

    private fun buildSettingsSearchBox(col: LinearLayout, d: Float, saved: HashMap<View, Int>): View {
        saved.clear()
        val wrap = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            tag = "keep"
            setPadding(0, 0, 0, dp(10f))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(10f) }
        }
        val noResult = TextView(this).apply {
            text = "Không có cài đặt nào khớp"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            setTextColor(palette.textSecondary)
            setPadding(dp(6f), dp(8f), 0, 0)
            visibility = View.GONE
        }
        val input = android.widget.EditText(this).apply {
            hint = "Tìm cài đặt…"
            contentDescription = "Tìm cài đặt"
            maxLines = 1
            inputType = android.text.InputType.TYPE_CLASS_TEXT
            imeOptions = android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            setTextColor(palette.textPrimary)
            setHintTextColor(palette.textMuted)
            minHeight = dp(48f)
            setPadding(dp(16f), dp(10f), dp(16f), dp(10f))
            background = UnifiedGlassTokens.glassCard(palette, d, radiusDp = 24f)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
            addTextChangedListener(object : android.text.TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
                override fun afterTextChanged(s: android.text.Editable?) {
                    val query = s?.toString().orEmpty()
                    val hits = filterShieldSettings(col, query, saved)
                    (col.parent as? ScrollView)?.scrollTo(0, 0)
                    noResult.visibility = if (query.isNotBlank() && hits == 0) View.VISIBLE else View.GONE
                }
            })
        }
        wrap.addView(input)
        wrap.addView(noResult)
        return wrap
    }

    private fun maybeShowOnboarding() {
        if (prefs.onboardingShown || isFinishing || isDestroyed) return
        val d = resources.displayMetrics.density
        val (granted, card) = buildColorOsPermissionGuardCard(d)
        prefs.onboardingShown = true
        if (granted >= 4) return
        val content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        listOf(
            "1 · Trình gọi mặc định: để nhận và thực hiện cuộc gọi.",
            "2 · Lọc cuộc gọi rác: chặn trước khi đổ chuông.",
            "3 · Hiển thị trên ứng dụng khác: viên thuốc nổi và thẻ cuộc gọi đến.",
            "4 · Chạy nền: để hệ thống không tắt ứng dụng."
        ).forEach { line ->
            content.addView(TextView(this).apply {
                text = line
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                setTextColor(palette.textSecondary)
                setPadding(0, dp(2f), 0, dp(2f))
            })
        }
        val cardHost = FrameLayout(this).apply { addView(card) }
        content.addView(
            cardHost,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(8f) }
        )
        onboardingCardHost = cardHost
        LiquidGlassBottomSheet.showContent(
            context = this,
            palette = palette,
            title = "Thiết lập trong 4 bước",
            subtitle = "Chạm Cấp quyền ở từng mục. Bạn có thể làm sau trong tab Khiên AI.",
            content = content,
            closeLabel = "Xong"
        ) {
            onboardingCardHost = null
        }
    }

    private fun refreshPermissionCardIfShown() {
        refreshShieldStatusCard()
        onboardingCardHost?.let { host ->
            val (_, card) = buildColorOsPermissionGuardCard(resources.displayMetrics.density)
            host.removeAllViews()
            host.addView(card)
        }
        val holder = permCardHolder ?: return
        val d = resources.displayMetrics.density
        val (granted, card) = buildColorOsPermissionGuardCard(d)
        holder.removeAllViews()
        holder.addView(card)
        permBadgeTv?.apply {
            text = "$granted/4 đã cấp"
            setTextColor(if (granted == 4) palette.accentEmerald else palette.accentAmber)
        }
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
            background = UnifiedGlassTokens.glassCard(palette, d, radiusDp = 11f, tintColor = palette.accentEmerald, tintStrength = 0.20f)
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
            // Trình gọi mặc định đã tự được lọc cuộc gọi, không cần cấp thêm vai trò riêng.
            isDialerHeld || rm?.isRoleHeld(RoleManager.ROLE_CALL_SCREENING) == true
        } else true
        val canOverlay = Settings.canDrawOverlays(this)
        val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager
        val ignoringBattery = pm?.isIgnoringBatteryOptimizations(packageName) == true

        val checks = listOf(
            Triple("Trình gọi điện mặc định", isDialerHeld) { requestRole(RoleManager.ROLE_DIALER) },
            Triple("Dịch vụ lọc cuộc gọi rác", isScreeningHeld) { requestRole(RoleManager.ROLE_CALL_SCREENING) },
            Triple("Hiển thị trên ứng dụng khác", canOverlay) {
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

        card.addView(TextView(this).apply {
            text = "Biểu tượng ứng dụng ngoài Màn hình chính"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(palette.textPrimary)
            setPadding(0, 0, 0, dp(8f))
        })

        val activeIconStyle = AppIconStyle.fromId(prefs.appIconStyleId)
        val iconRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(14f) }
        }
        val iconTiles = mutableListOf<LinearLayout>()
        AppIconStyle.entries.forEachIndexed { idx, style ->
            val selected = style == activeIconStyle
            val tile = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setPadding(dp(6f), dp(10f), dp(6f), dp(8f))
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    if (idx < 2) marginEnd = dp(8f)
                }
                background = UnifiedGlassTokens.glassCard(
                    palette, d, radiusDp = 16f,
                    tintColor = if (selected) palette.accentEmerald else null,
                    tintStrength = 0.28f
                )
                setOnClickListener {
                    triggerHaptic()
                    if (prefs.appIconStyleId != style.id) {
                        prefs.appIconStyleId = style.id
                        val ok = AppIconManager.applyIconStyle(this@MainDialerActivity, style)
                        iconTiles.forEachIndexed { tIdx, tView ->
                            val isSel = AppIconStyle.entries[tIdx] == style
                            tView.background = UnifiedGlassTokens.glassCard(
                                palette, d, radiusDp = 16f,
                                tintColor = if (isSel) palette.accentEmerald else null,
                                tintStrength = 0.28f
                            )
                        }
                        Toast.makeText(
                            this@MainDialerActivity,
                            if (ok) "Đã đổi biểu tượng sang ${style.title} (Màn hình chính sẽ tự cập nhật sau vài giây)"
                            else "Không thể đổi biểu tượng trên launcher này.",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }
            }
            UnifiedGlassTokens.attachSpringPress(tile)
            tile.addView(ImageView(this).apply {
                setImageResource(style.previewDrawableRes)
                scaleType = ImageView.ScaleType.FIT_CENTER
                layoutParams = LinearLayout.LayoutParams(dp(54f), dp(54f))
            })
            tile.addView(TextView(this).apply {
                text = style.title
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
                typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                setTextColor(palette.textPrimary)
                gravity = Gravity.CENTER
                setPadding(0, dp(6f), 0, 0)
            })
            tile.addView(TextView(this).apply {
                text = style.subtitle
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
                setTextColor(palette.textSecondary)
                gravity = Gravity.CENTER
            })
            iconTiles.add(tile)
            iconRow.addView(tile)
        }
        card.addView(iconRow)

        card.addView(buildGlassToggleCard(
            iconRes = R.drawable.ic_sliders,
            title = "Đồng bộ giao diện Kính với Bàn phím",
            subtitle = "Áp dụng màu nhấn & độ sáng viền kính (viền ${prefs.ecosystemBorderGlowPct}%)",
            checked = prefs.ecosystemGlassSyncEnabled
        ) {
            prefs.ecosystemGlassSyncEnabled = it
            rebuildShell()
        })

        val btnImportGlassJson = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(38f)
            ).apply { bottomMargin = dp(10f) }
            background = UnifiedGlassTokens.glassCard(palette, d, radiusDp = 13f, tintColor = palette.accentCobalt, tintStrength = 0.16f)
            addView(vecIcon(R.drawable.ic_link_url, 14f, palette.accentCobalt).apply {
                (layoutParams as LinearLayout.LayoutParams).marginEnd = dp(6f)
            })
            addView(TextView(this@MainDialerActivity).apply {
                text = "Nạp JSON Kính từ Bàn phím ColorOS 17"
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                setTextColor(palette.accentCobalt)
            })
            setOnClickListener { importEcosystemGlassLauncher.launch(arrayOf("application/json", "*/*")) }
        }
        card.addView(btnImportGlassJson)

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
                    tintColor = if (active) palette.accentEmerald else null,
                    tintStrength = 0.30f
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

        card.addView(buildGlassToggleCard(
            iconRes = R.drawable.ic_sliders,
            title = "Tương phản cao",
            subtitle = "Chữ đậm màu hơn, viền và nền kính rõ nét hơn",
            checked = prefs.highContrastEnabled
        ) { on ->
            prefs.highContrastEnabled = on
            rebuildShell()
        })
        card.addView(buildGlassToggleCard(
            iconRes = R.drawable.ic_sliders,
            title = "Giảm chuyển động",
            subtitle = "Bỏ hiệu ứng lò xo, trượt và phóng to khi chuyển màn hình",
            checked = prefs.reduceMotionEnabled
        ) { on ->
            prefs.reduceMotionEnabled = on
            UnifiedGlassTokens.reduceMotion = on
        })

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

        card.addView(TextView(this).apply {
            text = "Âm thanh bàn phím kính (Liquid Key Audio)"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            setTextColor(palette.textPrimary)
            setPadding(0, dp(8f), 0, dp(6f))
        })
        val audioRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(36f)
            ).apply { bottomMargin = dp(8f) }
        }
        val audioBtns = mutableListOf<TextView>()
        LiquidKeyAudioEngine.KeyAudioMode.entries.forEachIndexed { idx, mode ->
            val btn = TextView(this).apply {
                text = mode.label
                gravity = Gravity.CENTER
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f).apply {
                    if (idx < 2) marginEnd = dp(6f)
                }
                val active = prefs.keyAudioModeId == mode.id
                background = UnifiedGlassTokens.glassCard(
                    palette, d, radiusDp = 13f,
                    tintColor = if (active) palette.accentEmerald else null,
                    tintStrength = 0.28f
                )
                setTextColor(if (active) palette.textPrimary else palette.textSecondary)
                setOnClickListener {
                    prefs.keyAudioModeId = mode.id
                    LiquidKeyAudioEngine.playKeyFeedback(this@MainDialerActivity, prefs, '5')
                    audioBtns.forEachIndexed { bIdx, tv ->
                        val isAct = LiquidKeyAudioEngine.KeyAudioMode.entries[bIdx] == mode
                        tv.background = UnifiedGlassTokens.glassCard(
                            palette, d, radiusDp = 13f,
                            tintColor = if (isAct) palette.accentEmerald else null,
                            tintStrength = 0.28f
                        )
                        tv.setTextColor(if (isAct) palette.textPrimary else palette.textSecondary)
                    }
                }
            }
            audioBtns.add(btn)
            audioRow.addView(btn)
        }
        card.addView(audioRow)

        val tvHaptic = TextView(this).apply {
            text = "Cường độ rung Haptic: ${prefs.hapticStrengthPct}%"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            setTextColor(palette.textPrimary)
        }
        val sliderHaptic = LiquidGlassSlider(
            context = this,
            palette = palette,
            minValue = 0,
            maxValue = 100,
            initialValue = prefs.hapticStrengthPct,
            onProgressChanged = { v ->
                prefs.hapticStrengthPct = v
                tvHaptic.text = "Cường độ rung Haptic: $v%"
            },
            onTrackingStopped = {
                LiquidKeyAudioEngine.triggerScaledHaptic(this, prefs.hapticStrengthPct, 14L)
            }
        )
        card.addView(tvHaptic)
        card.addView(sliderHaptic)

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
            text = "Kiểm tra cập nhật APK (v${currentVersionName()})"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(palette.accentEmerald)
        }
        val btnUpdate = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(42f)
            ).apply { topMargin = dp(8f) }
            background = UnifiedGlassTokens.glassCard(palette, d, radiusDp = 14f, tintColor = palette.accentEmerald, tintStrength = 0.16f)
            addView(vecIcon(R.drawable.ic_update_cloud, 15f, palette.accentEmerald).apply {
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
                        val curVersion = pkgInfo.versionName ?: "0"
                        if (InAppUpdateManager.isNewerVersion(rel.tagName, curVersion) && rel.apkDownloadUrl.isNotEmpty()) {
                            tvUpdate.text = "Đang tải ${rel.tagName}..."
                            InAppUpdateManager.downloadAndPromptInstall(this@MainDialerActivity, rel.apkDownloadUrl) { _, msg ->
                                Toast.makeText(this@MainDialerActivity, msg, Toast.LENGTH_LONG).show()
                            }
                        } else {
                            tvUpdate.text = "Đang dùng bản mới nhất (${rel.tagName})"
                        }
                    }.onFailure {
                        tvUpdate.text = "Kiểm tra cập nhật APK (v${currentVersionName()})"
                        Toast.makeText(this@MainDialerActivity, "Chưa có bản Release mới trên GitHub.", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }
        card.addView(btnUpdate)
        return card
    }

    private fun currentVersionName(): String {
        return try {
            val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                packageManager.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                packageManager.getPackageInfo(packageName, 0)
            }
            info.versionName ?: "?"
        } catch (e: Exception) {
            "?"
        }
    }

    private fun showContactActionsSheet(contact: ContactItem, anchorView: View? = null) {
        val savedNote = prefs.getCallNote(contact.normalizedNumber)
        val sub = buildString {
            append(contact.phoneNumber)
            append(" · ")
            append(VietnamesePhoneClassifier.detectVietnameseCarrier(contact.normalizedNumber))
            if (savedNote.isNotEmpty()) append(" · $savedNote")
        }
        val contactQuick = listOf(
            FloatingGlassContextPopup.QuickAction(
                iconRes = R.drawable.ic_phone_filled,
                label = "Gọi",
                accentColor = palette.accentEmerald
            ) { repo.placeCall(contact.normalizedNumber) },
            FloatingGlassContextPopup.QuickAction(
                iconRes = R.drawable.ic_copy_number,
                label = "Sao chép",
                accentColor = palette.accentCobalt
            ) { copyPhoneNumberToClipboard(contact.phoneNumber) },
            FloatingGlassContextPopup.QuickAction(
                iconRes = R.drawable.ic_sms_quick,
                label = "SMS",
                accentColor = palette.accentAmber
            ) { ZaloLauncher.openSmsComposer(this, contact.normalizedNumber) },
            FloatingGlassContextPopup.QuickAction(
                iconRes = R.drawable.ic_chat_multi,
                label = "Chat",
                accentColor = palette.accentCobalt
            ) { showMultiMessengerSheet(contact.name, contact.normalizedNumber) }
        )
        val isVip = prefs.isVipNumber(contact.normalizedNumber)
        val extraCallRows = contact.extraNumbers.map { other ->
            FloatingGlassContextPopup.MenuRow(
                iconRes = R.drawable.ic_phone_filled,
                title = "Gọi ${other.phoneNumber}",
                accentColor = palette.accentEmerald
            ) { repo.placeCall(other.normalizedNumber) }
        }
        val contactRows = extraCallRows + listOf(
            FloatingGlassContextPopup.MenuRow(
                iconRes = R.drawable.ic_edit_pen,
                title = "Sửa tên / số liên hệ"
            ) { showEditContactSheet(contact) },
            FloatingGlassContextPopup.MenuRow(
                iconRes = R.drawable.ic_star_filled,
                title = if (contact.isStarred) "Bỏ Yêu thích (★)" else "Ghim Yêu thích (★)",
                accentColor = palette.accentAmber
            ) {
                runInBackground {
                    val ok = ContactMerger.allIds(contact).map {
                        ContactMaintenanceEngine.setContactStarred(this@MainDialerActivity, it, !contact.isStarred)
                    }.all { it }
                    runOnUiThread {
                        if (ok) {
                            Toast.makeText(
                                this@MainDialerActivity,
                                if (!contact.isStarred) "Đã ghim Yêu thích ${contact.name}" else "Đã bỏ Yêu thích ${contact.name}",
                                Toast.LENGTH_SHORT
                            ).show()
                            refreshDataAsync()
                        } else {
                            Toast.makeText(this@MainDialerActivity, "Cần quyền Ghi Danh bạ.", Toast.LENGTH_SHORT).show()
                        }
                    }
                }
            },
            FloatingGlassContextPopup.MenuRow(
                iconRes = R.drawable.ic_history_detail,
                title = "Lịch sử cuộc gọi"
            ) { showNumberHistorySheet(contact.name, contact.normalizedNumber) },
            FloatingGlassContextPopup.MenuRow(
                iconRes = R.drawable.ic_call_note,
                title = if (savedNote.isNotEmpty()) "Sửa ghi chú" else "Thêm ghi chú"
            ) {
                LiquidGlassBottomSheet.showTextInput(
                    context = this,
                    palette = palette,
                    title = "Ghi chú · ${contact.name}",
                    subtitle = "Hiện ngay dưới tên người gọi khi đổ chuông",
                    hint = "Nhập ghi chú ngắn...",
                    initialText = savedNote,
                    confirmLabel = "Lưu"
                ) { text ->
                    prefs.saveCallNote(contact.normalizedNumber, text.trim())
                    Toast.makeText(this, "Đã lưu ghi chú cho ${contact.name}", Toast.LENGTH_SHORT).show()
                }
            },
            FloatingGlassContextPopup.MenuRow(
                iconRes = R.drawable.ic_vip_crown,
                title = if (isVip) "Gỡ VIP vượt rào" else "Thêm VIP vượt rào",
                accentColor = palette.accentAmber
            ) {
                if (isVip) {
                    prefs.removeVipNumber(contact.normalizedNumber)
                    Toast.makeText(this, "Đã gỡ ${contact.name} khỏi VIP", Toast.LENGTH_SHORT).show()
                } else {
                    prefs.addVipNumber(contact.normalizedNumber)
                    Toast.makeText(this, "Đã thêm ${contact.name} vào VIP", Toast.LENGTH_SHORT).show()
                }
                rebuildShieldPageOnly()
            },
            FloatingGlassContextPopup.MenuRow(
                iconRes = R.drawable.ic_poster_photo,
                title = "Contact Poster 3D",
                accentColor = palette.accentEmerald
            ) { showPosterOptionsSheet(contact.normalizedNumber, contact.name) },
            FloatingGlassContextPopup.MenuRow(
                iconRes = R.drawable.ic_trash_delete,
                title = "Xóa liên hệ",
                isDestructive = true
            ) { showConfirmDeleteContactSheet(contact) }
        )
        FloatingGlassContextPopup.show(
            context = this,
            palette = palette,
            anchorView = anchorView,
            title = contact.name,
            subtitle = sub,
            quickActions = contactQuick,
            rows = contactRows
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
                AppShortcutPublisher.refreshDynamicShortcuts(this, prefs)
                SlateGlassDialerWidgetProvider.refreshAllWidgets(this)
                Toast.makeText(this, "Đã gắn ${contact.name} vào phím $digit", Toast.LENGTH_SHORT).show()
                rebuildKeypadDrawerOnly()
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
                accentColor = if (entry != null) palette.accentEmerald else null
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
                    accentColor = if (c.isStarred) palette.accentAmber else palette.accentEmerald
                ) {
                    prefs.setSpeedDial(digit, c.name, c.normalizedNumber)
                    Toast.makeText(this, "Đã gắn ${c.name} vào phím $digit", Toast.LENGTH_SHORT).show()
                    rebuildKeypadDrawerOnly()
                    rebuildShieldPageOnly()
                }
            )
        }
        actions.add(
            LiquidGlassBottomSheet.ActionRow(
                iconRes = R.drawable.ic_plus,
                title = "Nhập số điện thoại thủ công...",
                accentColor = palette.accentCobalt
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
                        rebuildKeypadDrawerOnly()
                        rebuildShieldPageOnly()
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
                    rebuildKeypadDrawerOnly()
                    rebuildShieldPageOnly()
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
                    accentColor = palette.accentEmerald
                ) {
                    prefs.shieldNightStartHour = start.first
                    prefs.shieldNightStartMinute = start.second
                    prefs.shieldNightEndHour = end.first
                    prefs.shieldNightEndMinute = end.second
                    prefs.shieldScheduleEnabled = true
                    updateDynamicCapsuleStatus()
                    rebuildShieldPageOnly()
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
                subtitle = "Chưa có số nào bị chặn. Bạn có thể bấm 'Đồng bộ chặn máy' để nhập số từ máy.",
                actions = listOf(
                    LiquidGlassBottomSheet.ActionRow(
                        iconRes = R.drawable.ic_sync_system,
                        title = "Đồng bộ từ Danh sách chặn hệ thống",
                        accentColor = palette.accentEmerald
                    ) {
                        runInBackground {
                            val rep = SystemBlockedNumberSync.syncTwoWay(this)
                            runOnUiThread {
                                Toast.makeText(this, rep.message, Toast.LENGTH_LONG).show()
                                rebuildShieldPageOnly()
                                refreshDataAsync()
                            }
                        }
                    }
                )
            )
            return
        }
        val rows = blocked.take(300).map { num ->
            val formatted = VietnamesePhoneClassifier.formatDisplayNumber(num)
            LiquidGlassBottomSheet.ActionRow(
                iconRes = R.drawable.ic_status_blocked,
                title = "Bỏ chặn · $formatted",
                accentColor = palette.accentCoral
            ) {
                repo.unblockNumber(num)
                Toast.makeText(this, "Đã bỏ chặn $formatted (App & Hệ thống)", Toast.LENGTH_SHORT).show()
                rebuildShieldPageOnly()
                refreshDataAsync()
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

    private fun showCallBackReminderSheet(rawNumber: String, displayName: String) {
        val options = listOf(
            "Sau 15 phút" to 15,
            "Sau 30 phút" to 30,
            "Sau 1 giờ" to 60,
            "Sau 2 giờ" to 120
        )
        LiquidGlassBottomSheet.showActions(
            context = this,
            palette = palette,
            title = "Nhắc gọi lại · $displayName",
            subtitle = "Hệ thống sẽ gửi thông báo kèm nút Gọi ngay khi đến giờ",
            actions = options.map { (label, mins) ->
                LiquidGlassBottomSheet.ActionRow(
                    iconRes = R.drawable.ic_alarm_callback,
                    title = label,
                    accentColor = palette.accentEmerald
                ) {
                    val ok = CallBackReminderScheduler.scheduleReminder(this, rawNumber, displayName, mins)
                    Toast.makeText(
                        this,
                        if (ok) "Đã hẹn nhắc gọi lại $displayName ($label)" else "Không thể đặt lời nhắc.",
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        )
    }

    private fun showPosterOptionsSheet(normalizedNumber: String, displayName: String) {
        if (normalizedNumber.isBlank()) return
        val hasExisting = ContactPosterStore.hasPoster(this, normalizedNumber)
        val actions = mutableListOf(
            LiquidGlassBottomSheet.ActionRow(
                iconRes = R.drawable.ic_poster_photo,
                title = if (hasExisting) "Chọn ảnh nền mới từ Thư viện" else "Chọn ảnh từ Thư viện máy",
                accentColor = palette.accentEmerald
            ) {
                pendingPosterNumber = normalizedNumber
                pickContactPosterLauncher.launch(arrayOf("image/*"))
            }
        )
        if (hasExisting) {
            actions.add(
                LiquidGlassBottomSheet.ActionRow(
                    iconRes = R.drawable.ic_status_blocked,
                    title = "Xóa ảnh nền Contact Poster",
                    accentColor = palette.accentCoral
                ) {
                    ContactPosterStore.removePoster(this, normalizedNumber)
                    Toast.makeText(this, "Đã gỡ Contact Poster cho $displayName", Toast.LENGTH_SHORT).show()
                }
            )
        }
        LiquidGlassBottomSheet.showActions(
            context = this,
            palette = palette,
            title = "Contact Poster 3D · $displayName",
            subtitle = "Ảnh nền tràn viền hiển thị phía sau lớp kính mờ kèm hiệu ứng nghiêng 3D",
            actions = actions
        )
    }

    private fun showAutoRedialOffer(rawNum: String) {
        // Vòng gọi lại đang chạy cho chính số này thì để nó đếm tiếp lần sau.
        if (autoRedialActiveLoop && autoRedialNumber == rawNum) {
            updateDynamicCapsuleStatus()
            return
        }
        stopAutoRedial()
        autoRedialNumber = rawNum
        autoRedialTv?.text = "Máy bận · ${VietnamesePhoneClassifier.formatDisplayNumber(rawNum)}"
        autoRedialActionBtn?.visibility = View.VISIBLE
        autoRedialBanner?.let { banner ->
            UnifiedGlassTokens.springRevealView(banner, slideFromY = dp(18f).toFloat(), startScale = 0.94f)
        }
        // Lời mời tự ẩn sau 20 giây nếu không bấm gọi lại.
        mainUiHandler.postDelayed(dismissRedialOffer, 20_000L)
    }

    private fun startAutoRedialLoop() {
        val target = autoRedialNumber ?: return
        mainUiHandler.removeCallbacks(dismissRedialOffer)
        autoRedialActiveLoop = true
        autoRedialStartedAtMs = System.currentTimeMillis()
        autoRedialRemainingTries = 3
        autoRedialCountdownSec = 15
        autoRedialActionBtn?.visibility = View.GONE
        mainUiHandler.removeCallbacks(autoRedialTicker)
        mainUiHandler.post(autoRedialTicker)
        Toast.makeText(this, "Đang bật gọi lại tự động (3 lần · mỗi 15s) cho $target", Toast.LENGTH_SHORT).show()
    }

    private fun stopAutoRedial() {
        autoRedialActiveLoop = false
        mainUiHandler.removeCallbacks(autoRedialTicker)
        mainUiHandler.removeCallbacks(dismissRedialOffer)
        autoRedialBanner?.visibility = View.GONE
    }

    private fun showMultiMessengerSheet(displayName: String, rawNumber: String) {
        val platforms = MultiMessengerLauncher.getAvailablePlatforms(this)
        val actions = platforms.map { p ->
            LiquidGlassBottomSheet.ActionRow(
                iconRes = R.drawable.ic_chat_multi,
                title = "Mở ${p.label} 1 chạm",
                accentColor = if (p == MultiMessengerLauncher.Platform.WHATSAPP) palette.accentEmerald else palette.accentCobalt
            ) { MultiMessengerLauncher.openChat(this, p, rawNumber) }
        } + listOf(
            LiquidGlassBottomSheet.ActionRow(
                iconRes = R.drawable.ic_sms_quick,
                title = "Nhắn tin SMS chuẩn"
            ) { ZaloLauncher.openSmsComposer(this, rawNumber) }
        )
        LiquidGlassBottomSheet.showActions(
            context = this,
            palette = palette,
            title = "Nhắn tin nhanh · $displayName",
            subtitle = VietnamesePhoneClassifier.formatDisplayNumber(rawNumber),
            actions = actions
        )
    }

    private fun showCreateContactSheet(prefillPhone: String? = null) {
        val initialPhone = prefillPhone?.takeIf { it.isNotBlank() } ?: dialedDigits.toString()
        LiquidGlassBottomSheet.showTextInput(
            context = this,
            palette = palette,
            title = "Tạo liên hệ mới (Bước 1/2)",
            subtitle = if (initialPhone.isNotEmpty()) "Lưu số ${VietnamesePhoneClassifier.formatDisplayNumber(initialPhone)} vào Danh bạ" else "Nhập tên liên hệ cần lưu vào Danh bạ máy",
            hint = "Ví dụ: Nguyễn Minh Anh",
            confirmLabel = "Tiếp tục"
        ) { name ->
            val cleanName = name.trim()
            if (cleanName.isEmpty()) return@showTextInput
            LiquidGlassBottomSheet.showTextInput(
                context = this,
                palette = palette,
                title = "Số điện thoại của $cleanName (2/2)",
                subtitle = "Lưu trực tiếp vào Danh bạ Android",
                hint = "Ví dụ: 0987654321",
                initialText = initialPhone,
                numericOnly = true,
                confirmLabel = "Lưu danh bạ"
            ) { phone ->
                runInBackground {
                    val ok = ContactMaintenanceEngine.insertNewContact(this@MainDialerActivity, cleanName, phone)
                    runOnUiThread {
                        Toast.makeText(
                            this@MainDialerActivity,
                            if (ok) "Đã lưu liên hệ $cleanName!" else "Không thể lưu liên hệ (kiểm tra quyền Danh bạ).",
                            Toast.LENGTH_LONG
                        ).show()
                        if (ok) refreshDataAsync()
                    }
                }
            }
        }
    }

    private fun showContactMaintenanceSheet() {
        val dupes = ContactMaintenanceEngine.findDuplicateContacts(cachedContacts)
        val legacy11 = ContactMaintenanceEngine.findLegacy11DigitContacts(cachedContacts)
        val actions = mutableListOf<LiquidGlassBottomSheet.ActionRow>()

        actions.add(
            LiquidGlassBottomSheet.ActionRow(
                iconRes = R.drawable.ic_tools_clean,
                title = if (legacy11.isEmpty()) "Chuẩn hóa đầu số 11→10 số (Đã sạch 0 số)" else "Chuẩn hóa ${legacy11.size} số cũ 11 số về 10 số ngay",
                accentColor = if (legacy11.isNotEmpty()) palette.accentEmerald else palette.textSecondary
            ) {
                if (legacy11.isEmpty()) {
                    Toast.makeText(this, "Danh bạ của bạn không có đầu số cũ 11 số.", Toast.LENGTH_SHORT).show()
                } else {
                    runInBackground {
                        var updated = 0
                        for (cand in legacy11) {
                            if (ContactMaintenanceEngine.updateContactPhoneNumber(
                                    this@MainDialerActivity,
                                    cand.contact.id,
                                    cand.contact.rawNumber,
                                    cand.converted10Digit
                                )
                            ) updated++
                        }
                        runOnUiThread {
                            Toast.makeText(this@MainDialerActivity, "Đã chuẩn hóa $updated/${legacy11.size} số về 10 số!", Toast.LENGTH_LONG).show()
                            refreshDataAsync()
                        }
                    }
                }
            }
        )

        if (dupes.isEmpty()) {
            actions.add(
                LiquidGlassBottomSheet.ActionRow(
                    iconRes = R.drawable.ic_check_circle,
                    title = "Quét danh bạ trùng số (Không phát hiện trùng)",
                    accentColor = palette.accentEmerald
                ) {}
            )
        } else {
            for (d in dupes.take(12)) {
                val names = d.contacts.map { it.name }.distinct().joinToString(" / ")
                actions.add(
                    LiquidGlassBottomSheet.ActionRow(
                        iconRes = R.drawable.ic_status_warning,
                        title = "Trùng (${d.contacts.size}): $names · ${VietnamesePhoneClassifier.formatDisplayNumber(d.normalizedNumber)}",
                        accentColor = palette.accentAmber
                    ) {
                        repo.placeCall(d.normalizedNumber)
                    }
                )
            }
        }

        LiquidGlassBottomSheet.showActions(
            context = this,
            palette = palette,
            title = "Công cụ Tối ưu Danh bạ",
            subtitle = "Phát hiện ${dupes.size} nhóm trùng số · ${legacy11.size} đầu số cũ 11 số",
            actions = actions
        )
    }

    private fun showVipWhitelistManagerSheet() {
        val vips = prefs.getVipWhitelist().sorted()
        val actions = mutableListOf<LiquidGlassBottomSheet.ActionRow>()
        actions.add(
            LiquidGlassBottomSheet.ActionRow(
                iconRes = R.drawable.ic_plus,
                title = "Thêm số VIP vượt rào mới...",
                accentColor = palette.accentEmerald
            ) {
                LiquidGlassBottomSheet.showTextInput(
                    context = this,
                    palette = palette,
                    title = "Thêm số VIP vượt rào",
                    subtitle = "Luôn đổ chuông & nháy Flash ngay cả khi bật Chặn tối đa hoặc Tập trung ban đêm",
                    hint = "Nhập số điện thoại...",
                    numericOnly = true,
                    confirmLabel = "Thêm VIP"
                ) { raw ->
                    val norm = VietnamesePhoneClassifier.normalizeNumber(raw)
                    if (norm.length >= 4) {
                        prefs.addVipNumber(norm)
                        Toast.makeText(this, "Đã thêm ${VietnamesePhoneClassifier.formatDisplayNumber(norm)} vào VIP!", Toast.LENGTH_SHORT).show()
                        rebuildShieldPageOnly()
                    }
                }
            }
        )
        for (num in vips) {
            val name = repo.findContactNameByNumber(num)
            val label = if (name != null) "Gỡ VIP · $name (${VietnamesePhoneClassifier.formatDisplayNumber(num)})" else "Gỡ VIP · ${VietnamesePhoneClassifier.formatDisplayNumber(num)}"
            actions.add(
                LiquidGlassBottomSheet.ActionRow(
                    iconRes = R.drawable.ic_vip_crown,
                    title = label,
                    accentColor = palette.accentAmber
                ) {
                    prefs.removeVipNumber(num)
                    Toast.makeText(this, "Đã gỡ khỏi Danh sách VIP", Toast.LENGTH_SHORT).show()
                    rebuildShieldPageOnly()
                }
            )
        }
        LiquidGlassBottomSheet.showActions(
            context = this,
            palette = palette,
            title = "Danh sách VIP vượt rào (${vips.size})",
            subtitle = "Các số này luôn vượt qua chế độ Tập trung, Chặn tối đa & Hẹn giờ đêm",
            actions = actions
        )
    }

    private fun showShieldAuditLogSheet() {
        val logs = prefs.getShieldAuditLog()
        if (logs.isEmpty()) {
            Toast.makeText(this, "Chưa có cuộc gọi nào bị Khiên AI chặn hoặc tắt chuông.", Toast.LENGTH_SHORT).show()
            return
        }
        val rows = logs.take(20).map { entry ->
            val whyShort = entry.reasonsSummary.ifBlank { entry.categoryLabel }.take(54)
            LiquidGlassBottomSheet.ActionRow(
                iconRes = R.drawable.ic_audit_log,
                title = "${entry.displayNumber} (${entry.actionTaken} · Rủi ro ${entry.riskScore}/100) · $whyShort",
                accentColor = if (entry.riskScore >= 75) palette.accentCoral else palette.accentAmber
            ) {
                if (entry.normalizedNumber.isNotEmpty()) {
                    LiquidGlassBottomSheet.showActions(
                        context = this,
                        palette = palette,
                        title = "Xử lý số ${entry.displayNumber}",
                        subtitle = "Lý do chặn: ${entry.reasonsSummary.ifBlank { entry.categoryLabel }}",
                        actions = listOf(
                            LiquidGlassBottomSheet.ActionRow(
                                iconRes = R.drawable.ic_vip_crown,
                                title = "Bỏ chặn & thêm vào VIP vượt rào",
                                accentColor = palette.accentEmerald
                            ) {
                                repo.trustNumber(entry.normalizedNumber)
                                Toast.makeText(this, "Đã bỏ chặn & thêm ${entry.displayNumber} vào VIP!", Toast.LENGTH_LONG).show()
                                rebuildShieldPageOnly()
                                refreshDataAsync()
                            },
                            LiquidGlassBottomSheet.ActionRow(
                                iconRes = R.drawable.ic_phone_filled,
                                title = "Gọi lại số này",
                                accentColor = palette.accentCobalt
                            ) { repo.placeCall(entry.normalizedNumber) }
                        )
                    )
                }
            }
        }
        LiquidGlassBottomSheet.showActions(
            context = this,
            palette = palette,
            title = "Nhật ký kiểm tra Khiên AI (${logs.size})",
            subtitle = "Chạm vào bất kỳ dòng nào để xem lý do hoặc Bỏ chặn & thêm VIP 1 chạm",
            actions = rows
        )
    }

    private fun showDeleteCallGroupSheet(group: GroupedRecentCall) {
        val item = group.primary
        val titleName = item.cachedName ?: item.assessment.displayNumber
        val countLabel = if (group.count > 1) "${group.count} cuộc gọi liên tiếp" else "cuộc gọi này"
        val norm = item.assessment.normalizedNumber

        LiquidGlassBottomSheet.showActions(
            context = this,
            palette = palette,
            title = "Xóa nhật ký · $titleName",
            subtitle = "Chọn thao tác cho $countLabel (${item.assessment.displayNumber})",
            actions = listOf(
                LiquidGlassBottomSheet.ActionRow(
                    iconRes = R.drawable.ic_trash_delete,
                    title = "Xóa $countLabel khỏi Nhật ký",
                    accentColor = palette.accentCoral
                ) { deleteCallGroupNow(group) },
                LiquidGlassBottomSheet.ActionRow(
                    iconRes = R.drawable.ic_status_blocked,
                    title = "Chặn số này & Xóa khỏi Nhật ký",
                    accentColor = palette.accentCoral
                ) {
                    repo.blockNumber(norm, "Đã chặn thủ công")
                    deleteCallGroupNow(group)
                },
                LiquidGlassBottomSheet.ActionRow(
                    iconRes = R.drawable.ic_sms_quick,
                    title = "Chuyển sang Nhắn tin SMS",
                    accentColor = palette.accentCobalt
                ) { ZaloLauncher.openSmsComposer(this, item.number) }
            )
        )
    }

    private fun deleteCallGroupNow(group: GroupedRecentCall) {
        val ids = group.items.map { it.id }
        val idSet = ids.toSet()
        // Optimistic instant UI removal + async Android CallLog deletion
        cachedRecentCalls = cachedRecentCalls.filterNot { it.id in idSet }
        applyRecentCallsFilter()
        runInBackground {
            val deleted = repo.deleteCallLogIds(ids)
            runOnUiThread {
                Toast.makeText(
                    this@MainDialerActivity,
                    if (deleted > 0) "Đã xóa $deleted mục khỏi Nhật ký cuộc gọi"
                    else "Cần cấp quyền Ghi nhật ký cuộc gọi để xóa vĩnh viễn.",
                    Toast.LENGTH_SHORT
                ).show()
                refreshDataAsync()
            }
        }
    }

    private fun executeSwipeAction(group: GroupedRecentCall, action: SwipeActionOption) {
        val item = group.primary
        val titleName = item.cachedName ?: item.assessment.displayNumber
        val norm = item.assessment.normalizedNumber
        when (action) {
            SwipeActionOption.CALL -> repo.placeCall(item.number)
            SwipeActionOption.SMS -> ZaloLauncher.openSmsComposer(this, item.number)
            SwipeActionOption.ZALO -> {
                if (!ZaloLauncher.openZaloChat(this, item.number)) {
                    ZaloLauncher.openSmsComposer(this, item.number)
                }
            }
            SwipeActionOption.MULTI_CHAT -> showMultiMessengerSheet(titleName, item.number)
            SwipeActionOption.DELETE_OPTIONS -> showDeleteCallGroupSheet(group)
            SwipeActionOption.BLOCK_NOW -> {
                if (norm.isNotEmpty()) {
                    repo.blockNumber(norm, "Chặn nhanh bằng vuốt")
                    Toast.makeText(this, "Đã chặn ${item.assessment.displayNumber}", Toast.LENGTH_SHORT).show()
                    refreshDataAsync()
                }
            }
            SwipeActionOption.CALLBACK_REMINDER -> showCallBackReminderSheet(item.number, titleName)
            SwipeActionOption.NOTE_OR_TAG -> showQuickNoteOrTagSheet(group)
            SwipeActionOption.COPY_NUMBER -> copyPhoneNumberToClipboard(item.number)
            SwipeActionOption.NONE -> Unit
        }
    }

    private fun showQuickNoteOrTagSheet(group: GroupedRecentCall) {
        val item = group.primary
        val norm = item.assessment.normalizedNumber
        val titleName = item.cachedName ?: item.assessment.displayNumber
        val existingNote = if (norm.isNotEmpty()) prefs.getCallNote(norm) else ""

        LiquidGlassBottomSheet.showActions(
            context = this,
            palette = palette,
            title = "Ghi chú & Gắn nhãn · $titleName",
            subtitle = if (existingNote.isNotEmpty()) "Ghi chú hiện tại: $existingNote" else item.assessment.displayNumber,
            actions = listOf(
                LiquidGlassBottomSheet.ActionRow(
                    iconRes = R.drawable.ic_call_note,
                    title = if (existingNote.isNotEmpty()) "Sửa ghi chú cuộc gọi" else "Thêm ghi chú cho số này",
                    accentColor = palette.accentEmerald
                ) {
                    if (norm.isEmpty()) return@ActionRow
                    LiquidGlassBottomSheet.showTextInput(
                        context = this,
                        palette = palette,
                        title = "Ghi chú · $titleName",
                        subtitle = "Ghi chú sẽ tự hiển thị trên màn hình trước khi bạn nhấc máy",
                        hint = "Ví dụ: Shipper quen, Thợ điện, Khách hàng...",
                        initialText = existingNote,
                        confirmLabel = "Lưu ghi chú"
                    ) { text ->
                        prefs.saveCallNote(norm, text.trim())
                        Toast.makeText(this, "Đã lưu ghi chú cho $titleName", Toast.LENGTH_SHORT).show()
                    }
                },
                LiquidGlassBottomSheet.ActionRow(
                    iconRes = R.drawable.ic_tag_label,
                    title = "Gắn nhãn phân loại (Spam / Shipper / An toàn)",
                    accentColor = palette.accentAmber
                ) {
                    startActivity(Intent(this, PostCallTagActivity::class.java).apply {
                        putExtra("raw_number", item.number)
                    })
                }
            )
        )
    }

    private fun swipeOptionIconRes(opt: SwipeActionOption): Int = when (opt) {
        SwipeActionOption.CALL -> R.drawable.ic_phone_filled
        SwipeActionOption.SMS -> R.drawable.ic_sms_quick
        SwipeActionOption.ZALO -> R.drawable.ic_zalo_chat
        SwipeActionOption.MULTI_CHAT -> R.drawable.ic_chat_multi
        SwipeActionOption.DELETE_OPTIONS -> R.drawable.ic_trash_delete
        SwipeActionOption.BLOCK_NOW -> R.drawable.ic_status_blocked
        SwipeActionOption.CALLBACK_REMINDER -> R.drawable.ic_alarm_callback
        SwipeActionOption.NOTE_OR_TAG -> R.drawable.ic_call_note
        SwipeActionOption.COPY_NUMBER -> R.drawable.ic_copy_number
        SwipeActionOption.NONE -> R.drawable.ic_lock_privacy
    }

    private fun swipeOptionAccentColor(opt: SwipeActionOption): Int = when (opt) {
        SwipeActionOption.CALL -> palette.accentEmerald
        SwipeActionOption.SMS, SwipeActionOption.ZALO, SwipeActionOption.MULTI_CHAT -> palette.accentCobalt
        SwipeActionOption.DELETE_OPTIONS, SwipeActionOption.BLOCK_NOW -> palette.accentCoral
        SwipeActionOption.CALLBACK_REMINDER -> palette.accentAmber
        SwipeActionOption.NOTE_OR_TAG -> palette.accentEmerald
        SwipeActionOption.COPY_NUMBER -> palette.accentEmerald
        SwipeActionOption.NONE -> palette.textMuted
    }

    private fun showSwipeActionPickerSheet(isRightDirection: Boolean) {
        val current = if (isRightDirection) prefs.swipeRightAction else prefs.swipeLeftAction
        val dirLabel = if (isRightDirection) "Vuốt sang phải (→)" else "Vuốt sang trái (←)"
        val actions = SwipeActionOption.entries.map { opt ->
            val selectedTag = if (opt == current) "  ·  Đang chọn" else ""
            LiquidGlassBottomSheet.ActionRow(
                iconRes = swipeOptionIconRes(opt),
                title = "${opt.title}$selectedTag",
                accentColor = swipeOptionAccentColor(opt)
            ) {
                if (isRightDirection) {
                    prefs.swipeRightAction = opt
                } else {
                    prefs.swipeLeftAction = opt
                }
                Toast.makeText(this, "$dirLabel: ${opt.title}", Toast.LENGTH_SHORT).show()
                rebuildShieldPageOnly()
            }
        }
        LiquidGlassBottomSheet.showActions(
            context = this,
            palette = palette,
            title = "Chọn chức năng · $dirLabel",
            subtitle = "Đang dùng: ${current.title} (${current.description})",
            actions = actions
        )
    }

    private fun copyPhoneNumberToClipboard(rawNumber: String) {
        val norm = VietnamesePhoneClassifier.normalizeNumber(rawNumber).ifEmpty { rawNumber.trim() }
        if (norm.isEmpty()) return
        try {
            val cm = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            cm?.setPrimaryClip(ClipData.newPlainText("Số điện thoại", norm))
            Toast.makeText(
                this,
                "Đã sao chép: ${VietnamesePhoneClassifier.formatDisplayNumber(norm)}",
                Toast.LENGTH_SHORT
            ).show()
        } catch (_: Throwable) {
            Toast.makeText(this, "Không thể sao chép số điện thoại.", Toast.LENGTH_SHORT).show()
        }
    }

    private fun openNumberInKeypadForEdit(rawNumber: String) {
        val clean = rawNumber.filter { it in DIALABLE_CHARS }
        if (clean.isEmpty()) return
        dialedDigits.clear().append(clean)
        if (currentTab != 0) {
            switchToTab(0, animate = true)
        }
        keypadRefreshFn?.invoke()
        setKeypadOpen(true, animate = true)
    }

    private fun showNumberHistorySheet(displayName: String, rawNumber: String) {
        val norm = VietnamesePhoneClassifier.normalizeNumber(rawNumber)
        val tail = norm.takeLast(minOf(9, norm.length))
        val matching = cachedRecentCalls.filter { c ->
            val cn = c.assessment.normalizedNumber
            cn == norm || (tail.length >= 6 && cn.endsWith(tail))
        }
        val actions = mutableListOf<LiquidGlassBottomSheet.ActionRow>()
        if (matching.isEmpty()) {
            actions.add(
                LiquidGlassBottomSheet.ActionRow(
                    iconRes = R.drawable.ic_history_detail,
                    title = "Chưa có lịch sử cuộc gọi nào gần đây"
                ) {}
            )
        } else {
            for (c in matching.take(18)) {
                val typeStr = when (c.callType) {
                    CallLog.Calls.MISSED_TYPE -> "Cuộc gọi nhỡ"
                    CallLog.Calls.OUTGOING_TYPE -> "Gọi đi"
                    CallLog.Calls.BLOCKED_TYPE -> "Đã chặn"
                    CallLog.Calls.REJECTED_TYPE -> "Đã từ chối"
                    else -> "Gọi đến"
                }
                val rel = DateUtils.getRelativeTimeSpanString(
                    c.timestampMs, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS
                )
                val durStr = ContactMaintenanceEngine.formatDurationVi(c.durationSec)
                val accent = when (c.callType) {
                    CallLog.Calls.MISSED_TYPE, CallLog.Calls.BLOCKED_TYPE -> palette.accentCoral
                    CallLog.Calls.OUTGOING_TYPE -> palette.accentEmerald
                    else -> palette.accentCobalt
                }
                actions.add(
                    LiquidGlassBottomSheet.ActionRow(
                        iconRes = R.drawable.ic_history_detail,
                        title = "$typeStr · $rel · $durStr (${c.simSlotLabel})",
                        accentColor = accent
                    ) { repo.placeCall(rawNumber) }
                )
            }
            actions.add(
                LiquidGlassBottomSheet.ActionRow(
                    iconRes = R.drawable.ic_trash_delete,
                    title = "Xóa toàn bộ ${matching.size} cuộc gọi của số này",
                    accentColor = palette.accentCoral
                ) {
                    val ids = matching.map { it.id }
                    val idSet = ids.toSet()
                    cachedRecentCalls = cachedRecentCalls.filterNot { it.id in idSet }
                    applyRecentCallsFilter()
                    runInBackground {
                        val del = repo.deleteCallLogIds(ids)
                        runOnUiThread {
                            Toast.makeText(
                                this@MainDialerActivity,
                                if (del > 0) "Đã xóa $del cuộc gọi của $displayName" else "Không thể xóa nhật ký cuộc gọi.",
                                Toast.LENGTH_SHORT
                            ).show()
                            refreshDataAsync()
                        }
                    }
                }
            )
        }
        LiquidGlassBottomSheet.showActions(
            context = this,
            palette = palette,
            title = "Lịch sử gọi · $displayName",
            subtitle = "${VietnamesePhoneClassifier.formatDisplayNumber(rawNumber)} · ${matching.size} cuộc gọi gần nhất",
            actions = actions
        )
    }

    private fun showEditContactSheet(contact: ContactItem) {
        LiquidGlassBottomSheet.showActions(
            context = this,
            palette = palette,
            title = "Chỉnh sửa · ${contact.name}",
            subtitle = contact.phoneNumber,
            actions = listOf(
                LiquidGlassBottomSheet.ActionRow(
                    iconRes = R.drawable.ic_edit_pen,
                    title = "Đổi tên liên hệ",
                    accentColor = palette.accentEmerald
                ) {
                    LiquidGlassBottomSheet.showTextInput(
                        context = this,
                        palette = palette,
                        title = "Đổi tên liên hệ",
                        subtitle = "Cập nhật trực tiếp vào Danh bạ Android",
                        hint = "Nhập tên mới...",
                        initialText = contact.name,
                        confirmLabel = "Lưu tên"
                    ) { newName ->
                        runInBackground {
                            val ok = ContactMaintenanceEngine.updateContactDisplayName(this@MainDialerActivity, contact.id, newName)
                            runOnUiThread {
                                Toast.makeText(
                                    this@MainDialerActivity,
                                    if (ok) "Đã đổi tên thành ${newName.trim()}" else "Không thể đổi tên liên hệ này.",
                                    Toast.LENGTH_SHORT
                                ).show()
                                if (ok) refreshDataAsync()
                            }
                        }
                    }
                },
                LiquidGlassBottomSheet.ActionRow(
                    iconRes = R.drawable.ic_phone_outline,
                    title = "Đổi số điện thoại",
                    accentColor = palette.accentCobalt
                ) {
                    LiquidGlassBottomSheet.showTextInput(
                        context = this,
                        palette = palette,
                        title = "Đổi số · ${contact.name}",
                        subtitle = "Số hiện tại: ${contact.phoneNumber}",
                        hint = "Nhập số điện thoại mới...",
                        initialText = contact.normalizedNumber,
                        numericOnly = true,
                        confirmLabel = "Lưu số mới"
                    ) { newPhone ->
                        val cleanPhone = newPhone.trim()
                        if (cleanPhone.isEmpty()) return@showTextInput
                        runInBackground {
                            val ok = ContactMaintenanceEngine.updateContactPhoneNumber(
                                this@MainDialerActivity,
                                contact.id,
                                contact.rawNumber,
                                cleanPhone
                            )
                            runOnUiThread {
                                Toast.makeText(
                                    this@MainDialerActivity,
                                    if (ok) "Đã cập nhật số mới cho ${contact.name}" else "Không thể cập nhật số điện thoại.",
                                    Toast.LENGTH_SHORT
                                ).show()
                                if (ok) refreshDataAsync()
                            }
                        }
                    }
                }
            )
        )
    }

    private fun showConfirmDeleteContactSheet(contact: ContactItem) {
        LiquidGlassBottomSheet.showActions(
            context = this,
            palette = palette,
            title = "Xóa liên hệ ${contact.name}?",
            subtitle = "Số ${contact.phoneNumber} sẽ bị xóa khỏi Danh bạ Android",
            actions = listOf(
                LiquidGlassBottomSheet.ActionRow(
                    iconRes = R.drawable.ic_trash_delete,
                    title = "Xác nhận xóa ${contact.name}",
                    accentColor = palette.accentCoral
                ) {
                    runInBackground {
                        val ok = ContactMaintenanceEngine.deleteContact(this@MainDialerActivity, contact.id)
                        runOnUiThread {
                            Toast.makeText(
                                this@MainDialerActivity,
                                if (ok) "Đã xóa liên hệ ${contact.name}" else "Không thể xóa liên hệ (kiểm tra quyền Danh bạ).",
                                Toast.LENGTH_SHORT
                            ).show()
                            if (ok) refreshDataAsync()
                        }
                    }
                }
            )
        )
    }
}
