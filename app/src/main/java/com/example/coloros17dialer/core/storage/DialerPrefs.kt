package com.example.coloros17dialer.core.storage

import android.content.Context
import android.content.SharedPreferences
import com.example.coloros17dialer.core.model.CallerTrustLevel
import com.example.coloros17dialer.core.model.GlassThemeMode
import com.example.coloros17dialer.core.model.ShieldProfile
import com.example.coloros17dialer.core.model.SpeedDialEntry
import com.example.coloros17dialer.core.spam.ShieldScheduleEvaluator
import org.json.JSONArray
import org.json.JSONObject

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

    var announceHeadsetOnly: Boolean
        get() = prefs.getBoolean("announce_headset_only", true)
        set(v) = prefs.edit().putBoolean("announce_headset_only", v).apply()

    // --- v2.3 NEW: Community GitHub Spam DB & Android System Blocklist Sync ---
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
        out.put("version", 3)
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
            root.optJSONObject("speed_dials")?.let {
                prefs.edit().putString("speed_dial_json", it.toString()).apply()
            }
            true
        } catch (_: Throwable) {
            false
        }
    }
}
