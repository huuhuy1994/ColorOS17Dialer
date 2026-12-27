package com.example.coloros17dialer.core.storage

import android.content.Context
import android.content.SharedPreferences
import com.example.coloros17dialer.core.model.CallerTrustLevel
import com.example.coloros17dialer.core.model.GlassThemeMode
import com.example.coloros17dialer.core.model.ShieldProfile
import com.example.coloros17dialer.core.model.SpeedDialEntry
import com.example.coloros17dialer.core.model.SwipeActionOption
import com.example.coloros17dialer.core.record.AutoRecordMode
import com.example.coloros17dialer.core.spam.ShieldScheduleEvaluator
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

class DialerPrefs(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences("coloros17_dialer_prefs", Context.MODE_PRIVATE)

    // --- Shield & Spam Rules ---
    var shieldEnabled: Boolean
        get() = prefs.getBoolean("shield_enabled", true)
        set(v) = prefs.edit().putBoolean("shield_enabled", v).apply()

    var shieldProfile: ShieldProfile
        get() = ShieldProfile.fromId(prefs.getString("shield_profile", ShieldProfile.STANDARD.id))
        set(v) = prefs.edit().putString("shield_profile", v.id).apply()

    var blockInternationalWangiri: Boolean
        get() = prefs.getBoolean("block_intl_wangiri", true)
        set(v) = prefs.edit().putBoolean("block_intl_wangiri", v).apply()

    var blockAnonymousPrivate: Boolean
        get() = prefs.getBoolean("block_anonymous", true)
        set(v) = prefs.edit().putBoolean("block_anonymous", v).apply()

    var emergencyRepeatBypass: Boolean
        get() = prefs.getBoolean("emergency_repeat_bypass", true)
        set(v) = prefs.edit().putBoolean("emergency_repeat_bypass", v).apply()

    var blockedSpamCount: Int
        get() = prefs.getInt("blocked_spam_count", 0)
        set(v) = prefs.edit().putInt("blocked_spam_count", v.coerceAtLeast(0)).apply()

    var blockedScamCount: Int
        get() = prefs.getInt("blocked_scam_count", 0)
        set(v) = prefs.edit().putInt("blocked_scam_count", v.coerceAtLeast(0)).apply()

    var verifiedUtilityIdEnabled: Boolean
        get() = prefs.getBoolean("verified_utility_id_enabled", true)
        set(v) = prefs.edit().putBoolean("verified_utility_id_enabled", v).apply()

    var onboardingShown: Boolean
        get() = prefs.getBoolean("onboarding_v1_shown", false)
        set(v) = prefs.edit().putBoolean("onboarding_v1_shown", v).apply()

    var reduceMotionEnabled: Boolean
        get() = prefs.getBoolean("reduce_motion_enabled", false)
        set(v) = prefs.edit().putBoolean("reduce_motion_enabled", v).apply()

    var highContrastEnabled: Boolean
        get() = prefs.getBoolean("high_contrast_enabled", false)
        set(v) = prefs.edit().putBoolean("high_contrast_enabled", v).apply()

    var postCallTagEnabled: Boolean
        get() = prefs.getBoolean("post_call_tag_enabled", true)
        set(v) = prefs.edit().putBoolean("post_call_tag_enabled", v).apply()

    var preferredSimSlot: Int
        get() = prefs.getInt("preferred_sim_slot", 0)
        set(v) = prefs.edit().putInt("preferred_sim_slot", v.coerceIn(0, 1)).apply()

    // --- v2.2 NEW: Scheduled Shield AI ---
    var shieldScheduleEnabled: Boolean
        get() = prefs.getBoolean("shield_schedule_enabled", false)
        set(v) = prefs.edit().putBoolean("shield_schedule_enabled", v).apply()

    var shieldNightStartHour: Int
        get() = prefs.getInt("shield_night_start_hour", 22).coerceIn(0, 23)
        set(v) = prefs.edit().putInt("shield_night_start_hour", v.coerceIn(0, 23)).apply()

    var shieldNightStartMinute: Int
        get() = prefs.getInt("shield_night_start_min", 0).coerceIn(0, 59)
        set(v) = prefs.edit().putInt("shield_night_start_min", v.coerceIn(0, 59)).apply()

    var shieldNightEndHour: Int
        get() = prefs.getInt("shield_night_end_hour", 7).coerceIn(0, 23)
        set(v) = prefs.edit().putInt("shield_night_end_hour", v.coerceIn(0, 23)).apply()

    var shieldNightEndMinute: Int
        get() = prefs.getInt("shield_night_end_min", 0).coerceIn(0, 59)
        set(v) = prefs.edit().putInt("shield_night_end_min", v.coerceIn(0, 59)).apply()

    var shieldNoonRestEnabled: Boolean
        get() = prefs.getBoolean("shield_noon_rest_enabled", false)
        set(v) = prefs.edit().putBoolean("shield_noon_rest_enabled", v).apply()

    fun getScheduleConfig(): ShieldScheduleEvaluator.ScheduleConfig =
        ShieldScheduleEvaluator.ScheduleConfig(
            enabled = shieldScheduleEnabled,
            nightStartHour = shieldNightStartHour,
            nightStartMinute = shieldNightStartMinute,
            nightEndHour = shieldNightEndHour,
            nightEndMinute = shieldNightEndMinute,
            noonRestEnabled = shieldNoonRestEnabled
        )

    fun getEffectiveShieldProfile(): ShieldProfile =
        ShieldScheduleEvaluator.resolveEffectiveProfileNow(shieldProfile, getScheduleConfig())

    // --- v2.2 NEW: Call Log Grouping, Connect Haptic, Floating Mini Capsule & Voice Announcer ---
    var groupConsecutiveCalls: Boolean
        get() = prefs.getBoolean("group_consecutive_calls", true)
        set(v) = prefs.edit().putBoolean("group_consecutive_calls", v).apply()

    var vibrateOnCallConnect: Boolean
        get() = prefs.getBoolean("vibrate_on_call_connect", true)
        set(v) = prefs.edit().putBoolean("vibrate_on_call_connect", v).apply()

    var floatingMiniCapsuleEnabled: Boolean
        get() = prefs.getBoolean("floating_mini_capsule", true)
        set(v) = prefs.edit().putBoolean("floating_mini_capsule", v).apply()

    var announceCallerVoice: Boolean
        get() = prefs.getBoolean("announce_caller_voice", true)
        set(v) = prefs.edit().putBoolean("announce_caller_voice", v).apply()

    // --- Ghi âm cuộc gọi ---
    /** Người dùng đã đọc lưu ý trước khi ghi âm lần đầu. */
    var recordConsentShown: Boolean
        get() = prefs.getBoolean("record_consent_shown", false)
        set(v) = prefs.edit().putBoolean("record_consent_shown", v).apply()

    var autoRecordMode: AutoRecordMode
        get() = AutoRecordMode.fromId(prefs.getString("auto_record_mode", AutoRecordMode.OFF.id))
        set(v) = prefs.edit().putString("auto_record_mode", v.id).apply()

    /** Tự bật loa ngoài khi ghi bằng mic, để thu rõ tiếng người bên kia. */
    var recordAutoSpeaker: Boolean
        get() = prefs.getBoolean("record_auto_speaker", false)
        set(v) = prefs.edit().putBoolean("record_auto_speaker", v).apply()

    /** Số ngày giữ bản ghi âm; 0 là giữ mãi. */
    var recordKeepDays: Int
        get() = prefs.getInt("record_keep_days", 0)
        set(v) = prefs.edit().putInt("record_keep_days", v.coerceAtLeast(0)).apply()

    var announceHeadsetOnly: Boolean
        get() = prefs.getBoolean("announce_headset_only", true)
        set(v) = prefs.edit().putBoolean("announce_headset_only", v).apply()

    // --- v2.3 NEW: Community GitHub Spam DB & Android System Blocklist Sync ---
    // --- v5.0 NEW: Lock-Screen Privacy, Heads-Up Banner, Auto-Redial, Key Audio & Haptics, VIP Whitelist & Audit Log ---
    // --- v5.1 NEW: Customizable Left/Right Swipe Actions (9 options, Right=CALL, Left=SMS default) ---
    var swipeRightAction: SwipeActionOption
        get() = SwipeActionOption.fromId(
            prefs.getString("v51_swipe_right_action", SwipeActionOption.CALL.id),
            SwipeActionOption.CALL
        )
        set(v) = prefs.edit().putString("v51_swipe_right_action", v.id).apply()

    var swipeLeftAction: SwipeActionOption
        get() = SwipeActionOption.fromId(
            prefs.getString("v51_swipe_left_action", SwipeActionOption.SMS.id),
            SwipeActionOption.SMS
        )
        set(v) = prefs.edit().putString("v51_swipe_left_action", v.id).apply()

    var lockScreenPrivacyMask: Boolean
        get() = prefs.getBoolean("v5_lock_privacy_mask", false)
        set(v) = prefs.edit().putBoolean("v5_lock_privacy_mask", v).apply()

    var headsUpIncomingBannerEnabled: Boolean
        get() = prefs.getBoolean("v5_heads_up_banner", true)
        set(v) = prefs.edit().putBoolean("v5_heads_up_banner", v).apply()

    var autoRedialEnabled: Boolean
        get() = prefs.getBoolean("v5_auto_redial", true)
        set(v) = prefs.edit().putBoolean("v5_auto_redial", v).apply()

    var keyAudioModeId: String
        get() = prefs.getString("v5_key_audio_mode", "glass_drop") ?: "glass_drop"
        set(v) = prefs.edit().putString("v5_key_audio_mode", v).apply()

    var hapticStrengthPct: Int
        get() = prefs.getInt("v5_haptic_strength_pct", 65).coerceIn(0, 100)
        set(v) = prefs.edit().putInt("v5_haptic_strength_pct", v.coerceIn(0, 100)).apply()

    fun getVipWhitelist(): Set<String> =
        prefs.getStringSet("v5_vip_whitelist", emptySet())?.toSet() ?: emptySet()

    fun isVipNumber(normalized: String): Boolean =
        normalized.isNotBlank() && getVipWhitelist().contains(normalized)

    fun addVipNumber(normalized: String) {
        if (normalized.isBlank()) return
        val next = getVipWhitelist().toMutableSet().apply { add(normalized) }
        prefs.edit().putStringSet("v5_vip_whitelist", next).apply()
        removeBlockedNumber(normalized)
    }

    fun removeVipNumber(normalized: String) {
        if (normalized.isBlank()) return
        val next = getVipWhitelist().toMutableSet().apply { remove(normalized) }
        prefs.edit().putStringSet("v5_vip_whitelist", next).apply()
    }

    data class ShieldAuditEntry(
        val normalizedNumber: String,
        val displayNumber: String,
        val timestampMs: Long,
        val riskScore: Int,
        val actionTaken: String,
        val categoryLabel: String,
        val reasonsSummary: String
    )

    fun recordShieldAudit(entry: ShieldAuditEntry) {
        try {
            val arr = JSONArray(prefs.getString("v5_shield_audit_json", "[]") ?: "[]")
            val next = JSONArray()
            next.put(JSONObject().apply {
                put("num", entry.normalizedNumber)
                put("disp", entry.displayNumber)
                put("ts", entry.timestampMs)
                put("risk", entry.riskScore)
                put("act", entry.actionTaken)
                put("cat", entry.categoryLabel)
                put("why", entry.reasonsSummary)
            })
            val limit = minOf(arr.length(), 49)
            for (i in 0 until limit) next.put(arr.getJSONObject(i))
            prefs.edit().putString("v5_shield_audit_json", next.toString()).apply()
        } catch (_: Throwable) {
        }
    }

    fun getShieldAuditLog(): List<ShieldAuditEntry> {
        val out = ArrayList<ShieldAuditEntry>()
        try {
            val arr = JSONArray(prefs.getString("v5_shield_audit_json", "[]") ?: "[]")
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                out.add(
                    ShieldAuditEntry(
                        normalizedNumber = o.optString("num", ""),
                        displayNumber = o.optString("disp", ""),
                        timestampMs = o.optLong("ts", 0L),
                        riskScore = o.optInt("risk", 0),
                        actionTaken = o.optString("act", "Đã chặn"),
                        categoryLabel = o.optString("cat", "Spam"),
                        reasonsSummary = o.optString("why", "")
                    )
                )
            }
        } catch (_: Throwable) {
        }
        return out
    }

    fun getAllCallNotes(): Map<String, String> {
        val out = LinkedHashMap<String, String>()
        try {
            val root = JSONObject(prefs.getString("call_notes_json", "{}") ?: "{}")
            val it = root.keys()
            while (it.hasNext()) {
                val k = it.next()
                val v = root.optString(k, "")
                if (v.isNotBlank()) out[k] = v
            }
        } catch (_: Throwable) {
        }
        return out
    }

    fun getAllUserTagLabels(): Map<String, String> {
        val out = LinkedHashMap<String, String>()
        try {
            val root = JSONObject(prefs.getString("user_tags_json", "{}") ?: "{}")
            val it = root.keys()
            while (it.hasNext()) {
                val k = it.next()
                val obj = root.optJSONObject(k) ?: continue
                val lbl = obj.optString("label", "")
                if (lbl.isNotBlank()) out[k] = lbl
            }
        } catch (_: Throwable) {
        }
        return out
    }

    // --- v4.0 NEW: Swipe Actions, Smart Dual-SIM, Contact Poster Gyro, VIP Flash & Drive Mode ---
    var swipeActionsEnabled: Boolean
        get() = prefs.getBoolean("v4_swipe_actions", true)
        set(v) = prefs.edit().putBoolean("v4_swipe_actions", v).apply()

    var smartDualSimMemory: Boolean
        get() = prefs.getBoolean("v4_smart_dual_sim", true)
        set(v) = prefs.edit().putBoolean("v4_smart_dual_sim", v).apply()

    var gyroParallaxEnabled: Boolean
        get() = prefs.getBoolean("v4_gyro_parallax", true)
        set(v) = prefs.edit().putBoolean("v4_gyro_parallax", v).apply()

    var vipFlashOnSilent: Boolean
        get() = prefs.getBoolean("v4_vip_flash_silent", false)
        set(v) = prefs.edit().putBoolean("v4_vip_flash_silent", v).apply()

    var handsFreeDriveMode: Boolean
        get() = prefs.getBoolean("v4_hands_free_drive", false)
        set(v) = prefs.edit().putBoolean("v4_hands_free_drive", v).apply()

    fun saveContactSimSlot(normalizedNumber: String, slotIndex: Int) {
        if (normalizedNumber.isBlank()) return
        val root = JSONObject(prefs.getString("contact_sim_map_json", "{}") ?: "{}")
        root.put(normalizedNumber, slotIndex.coerceIn(0, 1))
        prefs.edit().putString("contact_sim_map_json", root.toString()).apply()
    }

    fun getContactSimSlot(normalizedNumber: String): Int? {
        if (normalizedNumber.isBlank()) return null
        return try {
            val root = JSONObject(prefs.getString("contact_sim_map_json", "{}") ?: "{}")
            if (root.has(normalizedNumber)) root.getInt(normalizedNumber).coerceIn(0, 1) else null
        } catch (_: Throwable) {
            null
        }
    }

    data class DailyShieldStat(val dayLabel: String, val blockedCount: Int)

    fun recordDailyBlockedEvent() {
        try {
            val fmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
            val key = fmt.format(Calendar.getInstance().time)
            val root = JSONObject(prefs.getString("weekly_shield_stats_json", "{}") ?: "{}")
            root.put(key, root.optInt(key, 0) + 1)
            // Prune entries older than 14 days
            val cal = Calendar.getInstance()
            val validKeys = (0..13).map { delta ->
                val c = (cal.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, -delta) }
                fmt.format(c.time)
            }.toSet()
            val keys = root.keys().asSequence().toList()
            for (k in keys) {
                if (k !in validKeys) root.remove(k)
            }
            prefs.edit().putString("weekly_shield_stats_json", root.toString()).apply()
        } catch (_: Throwable) {
        }
    }

    fun getLast7DaysStats(): List<DailyShieldStat> {
        val fmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val root = try {
            JSONObject(prefs.getString("weekly_shield_stats_json", "{}") ?: "{}")
        } catch (_: Throwable) {
            JSONObject()
        }
        val cal = Calendar.getInstance()
        val out = ArrayList<DailyShieldStat>(7)
        for (i in 6 downTo 0) {
            val c = (cal.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, -i) }
            val key = fmt.format(c.time)
            val dow = when (c.get(Calendar.DAY_OF_WEEK)) {
                Calendar.MONDAY -> "T2"
                Calendar.TUESDAY -> "T3"
                Calendar.WEDNESDAY -> "T4"
                Calendar.THURSDAY -> "T5"
                Calendar.FRIDAY -> "T6"
                Calendar.SATURDAY -> "T7"
                else -> "CN"
            }
            out.add(DailyShieldStat(dayLabel = dow, blockedCount = root.optInt(key, 0)))
        }
        return out
    }

    // --- v3.2 NEW: Daily Spam DB Auto-Sync & Ecosystem Glass Sync with Keyboard ---
    var autoDailySpamSync: Boolean
        get() = prefs.getBoolean("auto_daily_spam_sync", true)
        set(v) = prefs.edit().putBoolean("auto_daily_spam_sync", v).apply()

    var ecosystemGlassSyncEnabled: Boolean
        get() = prefs.getBoolean("ecosystem_glass_sync", true)
        set(v) = prefs.edit().putBoolean("ecosystem_glass_sync", v).apply()

    var ecosystemBorderGlowPct: Int
        get() = prefs.getInt("ecosystem_border_glow_pct", 65).coerceIn(0, 100)
        set(v) = prefs.edit().putInt("ecosystem_border_glow_pct", v.coerceIn(0, 100)).apply()

    var ecosystemAccentHex: String?
        get() = prefs.getString("ecosystem_accent_hex", null)?.takeIf { it.isNotBlank() }
        set(v) {
            if (v.isNullOrBlank()) prefs.edit().remove("ecosystem_accent_hex").apply()
            else prefs.edit().putString("ecosystem_accent_hex", v.trim()).apply()
        }

    var autoSyncSystemBlocked: Boolean
        get() = prefs.getBoolean("auto_sync_system_blocked", true)
        set(v) = prefs.edit().putBoolean("auto_sync_system_blocked", v).apply()

    var lastSystemBlockedSyncCount: Int
        get() = prefs.getInt("last_sys_block_count", 0)
        set(v) = prefs.edit().putInt("last_sys_block_count", v.coerceAtLeast(0)).apply()

    var lastSystemBlockedSyncAtMs: Long
        get() = prefs.getLong("last_sys_block_at_ms", 0L)
        set(v) = prefs.edit().putLong("last_sys_block_at_ms", v).apply()

    var communitySpamDbUrl: String
        get() = prefs.getString("community_spam_db_url", "https://raw.githubusercontent.com/Huuhuy1994/ColorOS17Dialer/main/spam_db_vn.json")
            ?: "https://raw.githubusercontent.com/Huuhuy1994/ColorOS17Dialer/main/spam_db_vn.json"
        set(v) = prefs.edit().putString("community_spam_db_url", v.trim()).apply()

    var communitySpamDbJson: String
        get() = prefs.getString("community_spam_db_json", "") ?: ""
        set(v) = prefs.edit().putString("community_spam_db_json", v).apply()

    var communitySpamDbVersion: String
        get() = prefs.getString("community_spam_db_version", "2026.12.15 (Mặc định)") ?: "2026.12.15 (Mặc định)"
        set(v) = prefs.edit().putString("community_spam_db_version", v).apply()

    var communitySpamDbSyncedAtMs: Long
        get() = prefs.getLong("community_spam_db_synced_ms", 0L)
        set(v) = prefs.edit().putLong("community_spam_db_synced_ms", v).apply()

    // --- 7 Smart Sensor Gestures ---
    var gestureFlipToSilence: Boolean
        get() = prefs.getBoolean("gesture_flip_silence", true)
        set(v) = prefs.edit().putBoolean("gesture_flip_silence", v).apply()

    var gestureRaiseToAnswer: Boolean
        get() = prefs.getBoolean("gesture_raise_answer", true)
        set(v) = prefs.edit().putBoolean("gesture_raise_answer", v).apply()

    var gesturePickupReduceRing: Boolean
        get() = prefs.getBoolean("gesture_pickup_reduce", true)
        set(v) = prefs.edit().putBoolean("gesture_pickup_reduce", v).apply()

    var gestureSmartSpeakerFlat: Boolean
        get() = prefs.getBoolean("gesture_smart_speaker", true)
        set(v) = prefs.edit().putBoolean("gesture_smart_speaker", v).apply()

    var gestureShakeToDecline: Boolean
        get() = prefs.getBoolean("gesture_shake_decline", false)
        set(v) = prefs.edit().putBoolean("gesture_shake_decline", v).apply()

    var shakeDeclineAutoSms: Boolean
        get() = prefs.getBoolean("shake_decline_sms", false)
        set(v) = prefs.edit().putBoolean("shake_decline_sms", v).apply()

    var gesturePocketGuard: Boolean
        get() = prefs.getBoolean("gesture_pocket_guard", true)
        set(v) = prefs.edit().putBoolean("gesture_pocket_guard", v).apply()

    var gestureHardwareKeyQuickSilence: Boolean
        get() = prefs.getBoolean("gesture_hw_key_silence", true)
        set(v) = prefs.edit().putBoolean("gesture_hw_key_silence", v).apply()

    // --- Unified Liquid Glass Visual Tokens ---
    var glassThemeMode: GlassThemeMode
        get() = GlassThemeMode.fromId(prefs.getString("glass_theme_mode", GlassThemeMode.SMOKED_SLATE.id))
        set(v) = prefs.edit().putString("glass_theme_mode", v.id).apply()

    var glassOpacityPct: Int
        get() = prefs.getInt("glass_opacity_pct", 74).coerceIn(20, 95)
        set(v) = prefs.edit().putInt("glass_opacity_pct", v.coerceIn(20, 95)).apply()

    var appIconStyleId: String
        get() = prefs.getString("app_icon_style_id", "slate") ?: "slate"
        set(v) = prefs.edit().putString("app_icon_style_id", v).apply()

    var glassBlurRadius: Int
        get() = prefs.getInt("glass_blur_radius", 42).coerceIn(0, 80)
        set(v) = prefs.edit().putInt("glass_blur_radius", v.coerceIn(0, 80)).apply()

    // --- v2.2 NEW: Speed Dial 2-9 ---
    fun setSpeedDial(digit: Int, name: String, normalizedNumber: String) {
        if (digit !in 2..9 || normalizedNumber.isBlank()) return
        val root = JSONObject(prefs.getString("speed_dial_json", "{}") ?: "{}")
        root.put(digit.toString(), JSONObject().apply {
            put("name", name.trim().ifEmpty { normalizedNumber })
            put("number", normalizedNumber.trim())
        })
        prefs.edit().putString("speed_dial_json", root.toString()).apply()
    }

    fun clearSpeedDial(digit: Int) {
        if (digit !in 2..9) return
        val root = JSONObject(prefs.getString("speed_dial_json", "{}") ?: "{}")
        root.remove(digit.toString())
        prefs.edit().putString("speed_dial_json", root.toString()).apply()
    }

    fun getSpeedDial(digit: Int): SpeedDialEntry? {
        if (digit !in 2..9) return null
        return try {
            val root = JSONObject(prefs.getString("speed_dial_json", "{}") ?: "{}")
            val key = digit.toString()
            if (!root.has(key)) return null
            val obj = root.getJSONObject(key)
            val num = obj.optString("number", "")
            if (num.isBlank()) return null
            SpeedDialEntry(digit, obj.optString("name", num), num)
        } catch (_: Throwable) {
            null
        }
    }

    fun getAllSpeedDials(): Map<Int, SpeedDialEntry> {
        val out = LinkedHashMap<Int, SpeedDialEntry>()
        for (d in 2..9) {
            getSpeedDial(d)?.let { out[d] = it }
        }
        return out
    }

    // --- Custom Blocked Numbers, Prefixes & User Quick Tags ---
    fun getBlockedNumbers(): Set<String> =
        prefs.getStringSet("blocked_numbers", emptySet())?.toSet() ?: emptySet()

    fun addBlockedNumber(normalized: String) {
        if (normalized.isBlank()) return
        val next = getBlockedNumbers().toMutableSet().apply { add(normalized) }
        prefs.edit().putStringSet("blocked_numbers", next).apply()
    }

    fun removeBlockedNumber(normalized: String) {
        if (normalized.isBlank()) return
        val next = getBlockedNumbers().toMutableSet().apply { remove(normalized) }
        prefs.edit().putStringSet("blocked_numbers", next).apply()
        // Also clear any SCAM_BLOCKED user tag so unblocking works completely!
        try {
            val root = JSONObject(prefs.getString("user_tags_json", "{}") ?: "{}")
            val obj = root.optJSONObject(normalized)
            if (obj != null && obj.optString("trust") == CallerTrustLevel.SCAM_BLOCKED.name) {
                root.remove(normalized)
                prefs.edit().putString("user_tags_json", root.toString()).apply()
            }
        } catch (_: Throwable) {
        }
    }

    fun getBlockedPrefixes(): Set<String> =
        prefs.getStringSet("blocked_prefixes", setOf("024888", "028999"))?.toSet() ?: emptySet()

    fun addBlockedPrefix(prefix: String) {
        val clean = prefix.filter { it.isDigit() }
        if (clean.length < 3) return
        val next = getBlockedPrefixes().toMutableSet().apply { add(clean) }
        prefs.edit().putStringSet("blocked_prefixes", next).apply()
    }

    fun removeBlockedPrefix(prefix: String) {
        val next = getBlockedPrefixes().toMutableSet().apply { remove(prefix) }
        prefs.edit().putStringSet("blocked_prefixes", next).apply()
    }

    data class UserTagEntry(val label: String, val trustLevel: CallerTrustLevel)

    fun saveUserTag(normalized: String, label: String, trustLevel: CallerTrustLevel) {
        if (normalized.isBlank()) return
        val root = JSONObject(prefs.getString("user_tags_json", "{}") ?: "{}")
        root.put(normalized, JSONObject().apply {
            put("label", label)
            put("trust", trustLevel.name)
        })
        prefs.edit().putString("user_tags_json", root.toString()).apply()
        if (trustLevel == CallerTrustLevel.SCAM_BLOCKED) {
            addBlockedNumber(normalized)
        } else {
            removeBlockedNumber(normalized)
        }
    }

    fun removeUserTag(normalized: String) {
        if (normalized.isBlank()) return
        val root = JSONObject(prefs.getString("user_tags_json", "{}") ?: "{}")
        root.remove(normalized)
        prefs.edit().putString("user_tags_json", root.toString()).apply()
    }

    fun getUserTag(normalized: String): UserTagEntry? {
        return try {
            val root = JSONObject(prefs.getString("user_tags_json", "{}") ?: "{}")
            if (!root.has(normalized)) return null
            val obj = root.getJSONObject(normalized)
            val label = obj.optString("label", "Đã gắn nhãn")
            val trustName = obj.optString("trust", CallerTrustLevel.NEUTRAL_UNKNOWN.name)
            val level = CallerTrustLevel.entries.firstOrNull { it.name == trustName }
                ?: CallerTrustLevel.NEUTRAL_UNKNOWN
            UserTagEntry(label, level)
        } catch (_: Throwable) {
            null
        }
    }

    fun saveCallNote(normalized: String, note: String) {
        if (normalized.isBlank()) return
        val root = JSONObject(prefs.getString("call_notes_json", "{}") ?: "{}")
        if (note.isBlank()) root.remove(normalized) else root.put(normalized, note.trim())
        prefs.edit().putString("call_notes_json", root.toString()).apply()
    }

    fun getCallNote(normalized: String): String =
        try {
            JSONObject(prefs.getString("call_notes_json", "{}") ?: "{}").optString(normalized, "")
        } catch (_: Throwable) {
            ""
        }

    fun recordAndCheckRepeatCall(normalized: String, nowMs: Long = System.currentTimeMillis()): Boolean {
        if (normalized.isBlank()) return false
        val windowMs = 3 * 60 * 1000L
        val root = JSONObject(prefs.getString("recent_unknown_calls_json", "{}") ?: "{}")
        val prevMs = root.optLong(normalized, 0L)
        root.put(normalized, nowMs)
        val keys = root.keys().asSequence().toList()
        for (k in keys) {
            if (nowMs - root.optLong(k, 0L) > windowMs * 2) root.remove(k)
        }
        prefs.edit().putString("recent_unknown_calls_json", root.toString()).apply()
        return prevMs > 0L && (nowMs - prevMs) in 1500L..windowMs
    }

    fun exportBackupJson(): String {
        val out = JSONObject()
        out.put("app", "ColorOS17Dialer")
        out.put("version", 5)
        out.put("v51_swipe_right_action", swipeRightAction.id)
        out.put("v51_swipe_left_action", swipeLeftAction.id)
        out.put("v5_lock_privacy_mask", lockScreenPrivacyMask)
        out.put("v5_heads_up_banner", headsUpIncomingBannerEnabled)
        out.put("v5_auto_redial", autoRedialEnabled)
        out.put("v5_key_audio_mode", keyAudioModeId)
        out.put("v5_haptic_strength_pct", hapticStrengthPct)
        out.put("v5_vip_whitelist", JSONArray(getVipWhitelist().toList()))
        out.put("v4_swipe_actions", swipeActionsEnabled)
        out.put("v4_smart_dual_sim", smartDualSimMemory)
        out.put("v4_gyro_parallax", gyroParallaxEnabled)
        out.put("v4_vip_flash_silent", vipFlashOnSilent)
        out.put("v4_hands_free_drive", handsFreeDriveMode)
        out.put("contact_sim_map", JSONObject(prefs.getString("contact_sim_map_json", "{}") ?: "{}"))
        out.put("auto_sync_system_blocked", autoSyncSystemBlocked)
        out.put("community_spam_db_url", communitySpamDbUrl)
        out.put("shield_enabled", shieldEnabled)
        out.put("shield_profile", shieldProfile.id)
        out.put("shield_schedule_enabled", shieldScheduleEnabled)
        out.put("shield_night_start_hour", shieldNightStartHour)
        out.put("shield_night_start_min", shieldNightStartMinute)
        out.put("shield_night_end_hour", shieldNightEndHour)
        out.put("shield_night_end_min", shieldNightEndMinute)
        out.put("shield_noon_rest_enabled", shieldNoonRestEnabled)
        out.put("block_intl_wangiri", blockInternationalWangiri)
        out.put("block_anonymous", blockAnonymousPrivate)
        out.put("emergency_repeat_bypass", emergencyRepeatBypass)
        out.put("group_consecutive_calls", groupConsecutiveCalls)
        out.put("vibrate_on_call_connect", vibrateOnCallConnect)
        out.put("floating_mini_capsule", floatingMiniCapsuleEnabled)
        out.put("announce_caller_voice", announceCallerVoice)
        out.put("announce_headset_only", announceHeadsetOnly)
        out.put("v6_auto_record_mode", autoRecordMode.id)
        out.put("v6_record_auto_speaker", recordAutoSpeaker)
        out.put("v6_record_keep_days", recordKeepDays)
        out.put("glass_theme_mode", glassThemeMode.id)
        out.put("glass_opacity_pct", glassOpacityPct)
        out.put("glass_blur_radius", glassBlurRadius)
        out.put("blocked_numbers", JSONArray(getBlockedNumbers().toList()))
        out.put("blocked_prefixes", JSONArray(getBlockedPrefixes().toList()))
        out.put("user_tags", JSONObject(prefs.getString("user_tags_json", "{}") ?: "{}"))
        out.put("call_notes", JSONObject(prefs.getString("call_notes_json", "{}") ?: "{}"))
        out.put("speed_dials", JSONObject(prefs.getString("speed_dial_json", "{}") ?: "{}"))
        return out.toString(2)
    }

    fun importBackupJson(jsonText: String): Boolean {
        return try {
            val root = JSONObject(jsonText)
            if (root.optString("app") != "ColorOS17Dialer") return false
            shieldEnabled = root.optBoolean("shield_enabled", true)
            shieldProfile = ShieldProfile.fromId(root.optString("shield_profile"))
            shieldScheduleEnabled = root.optBoolean("shield_schedule_enabled", false)
            shieldNightStartHour = root.optInt("shield_night_start_hour", 22)
            shieldNightStartMinute = root.optInt("shield_night_start_min", 0)
            shieldNightEndHour = root.optInt("shield_night_end_hour", 7)
            shieldNightEndMinute = root.optInt("shield_night_end_min", 0)
            shieldNoonRestEnabled = root.optBoolean("shield_noon_rest_enabled", false)
            blockInternationalWangiri = root.optBoolean("block_intl_wangiri", true)
            blockAnonymousPrivate = root.optBoolean("block_anonymous", true)
            emergencyRepeatBypass = root.optBoolean("emergency_repeat_bypass", true)
            groupConsecutiveCalls = root.optBoolean("group_consecutive_calls", true)
            vibrateOnCallConnect = root.optBoolean("vibrate_on_call_connect", true)
            floatingMiniCapsuleEnabled = root.optBoolean("floating_mini_capsule", true)
            announceCallerVoice = root.optBoolean("announce_caller_voice", true)
            announceHeadsetOnly = root.optBoolean("announce_headset_only", true)
            // Bản sao lưu cũ chưa có phần ghi âm thì giữ nguyên thiết lập hiện tại.
            if (root.has("v6_auto_record_mode")) {
                autoRecordMode = AutoRecordMode.fromId(root.optString("v6_auto_record_mode"))
                recordAutoSpeaker = root.optBoolean("v6_record_auto_speaker", false)
                recordKeepDays = root.optInt("v6_record_keep_days", 0)
            }
            autoSyncSystemBlocked = root.optBoolean("auto_sync_system_blocked", true)
            val savedUrl = root.optString("community_spam_db_url", "")
            if (savedUrl.isNotBlank()) communitySpamDbUrl = savedUrl
            glassThemeMode = GlassThemeMode.fromId(root.optString("glass_theme_mode"))
            glassOpacityPct = root.optInt("glass_opacity_pct", 74)
            glassBlurRadius = root.optInt("glass_blur_radius", 42)

            val nums = mutableSetOf<String>()
            val numArr = root.optJSONArray("blocked_numbers")
            if (numArr != null) {
                for (i in 0 until numArr.length()) nums.add(numArr.getString(i))
            }
            prefs.edit().putStringSet("blocked_numbers", nums).apply()

            val pfxs = mutableSetOf<String>()
            val pfxArr = root.optJSONArray("blocked_prefixes")
            if (pfxArr != null) {
                for (i in 0 until pfxArr.length()) pfxs.add(pfxArr.getString(i))
            }
            prefs.edit().putStringSet("blocked_prefixes", pfxs).apply()

            root.optJSONObject("user_tags")?.let {
                prefs.edit().putString("user_tags_json", it.toString()).apply()
            }
            root.optJSONObject("call_notes")?.let {
                prefs.edit().putString("call_notes_json", it.toString()).apply()
            }
            swipeRightAction = SwipeActionOption.fromId(root.optString("v51_swipe_right_action", ""), SwipeActionOption.CALL)
            swipeLeftAction = SwipeActionOption.fromId(root.optString("v51_swipe_left_action", ""), SwipeActionOption.SMS)
            lockScreenPrivacyMask = root.optBoolean("v5_lock_privacy_mask", false)
            headsUpIncomingBannerEnabled = root.optBoolean("v5_heads_up_banner", true)
            autoRedialEnabled = root.optBoolean("v5_auto_redial", true)
            keyAudioModeId = root.optString("v5_key_audio_mode", "glass_drop")
            hapticStrengthPct = root.optInt("v5_haptic_strength_pct", 65)
            root.optJSONArray("v5_vip_whitelist")?.let { arr ->
                val vips = mutableSetOf<String>()
                for (i in 0 until arr.length()) vips.add(arr.optString(i, ""))
                prefs.edit().putStringSet("v5_vip_whitelist", vips.filter { it.isNotBlank() }.toSet()).apply()
            }
            swipeActionsEnabled = root.optBoolean("v4_swipe_actions", true)
            smartDualSimMemory = root.optBoolean("v4_smart_dual_sim", true)
            gyroParallaxEnabled = root.optBoolean("v4_gyro_parallax", true)
            vipFlashOnSilent = root.optBoolean("v4_vip_flash_silent", false)
            handsFreeDriveMode = root.optBoolean("v4_hands_free_drive", false)
            root.optJSONObject("contact_sim_map")?.let {
                prefs.edit().putString("contact_sim_map_json", it.toString()).apply()
            }
            root.optJSONObject("speed_dials")?.let {
                prefs.edit().putString("speed_dial_json", it.toString()).apply()
            }
            true
        } catch (_: Throwable) {
            false
        }
    }
}
