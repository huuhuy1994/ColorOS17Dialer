package com.example.coloros17dialer.core.storage

import android.content.Context
import android.content.SharedPreferences
import com.example.coloros17dialer.core.model.CallerTrustLevel
import com.example.coloros17dialer.core.model.GlassThemeMode
import com.example.coloros17dialer.core.model.ShieldProfile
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

    var preferredSimSlot: Int
        get() = prefs.getInt("preferred_sim_slot", 0) // 0 = SIM 1, 1 = SIM 2
        set(v) = prefs.edit().putInt("preferred_sim_slot", v.coerceIn(0, 1)).apply()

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

    var glassBlurRadius: Int
        get() = prefs.getInt("glass_blur_radius", 42).coerceIn(0, 80)
        set(v) = prefs.edit().putInt("glass_blur_radius", v.coerceIn(0, 80)).apply()

    // --- Custom Blocked Numbers, Prefixes & User Quick Tags ---
    fun getBlockedNumbers(): Set<String> =
        prefs.getStringSet("blocked_numbers", emptySet())?.toSet() ?: emptySet()

    fun addBlockedNumber(normalized: String) {
        if (normalized.isBlank()) return
        val next = getBlockedNumbers().toMutableSet().apply { add(normalized) }
        prefs.edit().putStringSet("blocked_numbers", next).apply()
    }

    fun removeBlockedNumber(normalized: String) {
        val next = getBlockedNumbers().toMutableSet().apply { remove(normalized) }
        prefs.edit().putStringSet("blocked_numbers", next).apply()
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

    // Tracks recent unknown callers for "Emergency Repeat Breakthrough" (2 calls within 3 minutes)
    fun recordAndCheckRepeatCall(normalized: String, nowMs: Long = System.currentTimeMillis()): Boolean {
        if (normalized.isBlank()) return false
        val windowMs = 3 * 60 * 1000L
        val root = JSONObject(prefs.getString("recent_unknown_calls_json", "{}") ?: "{}")
        val prevMs = root.optLong(normalized, 0L)
        root.put(normalized, nowMs)
        // Prune stale timestamps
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
        out.put("version", 1)
        out.put("shield_enabled", shieldEnabled)
        out.put("shield_profile", shieldProfile.id)
        out.put("block_intl_wangiri", blockInternationalWangiri)
        out.put("block_anonymous", blockAnonymousPrivate)
        out.put("emergency_repeat_bypass", emergencyRepeatBypass)
        out.put("glass_theme_mode", glassThemeMode.id)
        out.put("glass_opacity_pct", glassOpacityPct)
        out.put("glass_blur_radius", glassBlurRadius)
        out.put("blocked_numbers", JSONArray(getBlockedNumbers().toList()))
        out.put("blocked_prefixes", JSONArray(getBlockedPrefixes().toList()))
        out.put("user_tags", JSONObject(prefs.getString("user_tags_json", "{}") ?: "{}"))
        out.put("call_notes", JSONObject(prefs.getString("call_notes_json", "{}") ?: "{}"))
        return out.toString(2)
    }

    fun importBackupJson(jsonText: String): Boolean {
        return try {
            val root = JSONObject(jsonText)
            if (root.optString("app") != "ColorOS17Dialer") return false
            shieldEnabled = root.optBoolean("shield_enabled", true)
            shieldProfile = ShieldProfile.fromId(root.optString("shield_profile"))
            blockInternationalWangiri = root.optBoolean("block_intl_wangiri", true)
            blockAnonymousPrivate = root.optBoolean("block_anonymous", true)
            emergencyRepeatBypass = root.optBoolean("emergency_repeat_bypass", true)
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
            true
        } catch (_: Throwable) {
            false
        }
    }
}
