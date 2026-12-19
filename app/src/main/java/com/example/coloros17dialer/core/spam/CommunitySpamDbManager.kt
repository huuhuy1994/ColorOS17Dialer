package com.example.coloros17dialer.core.spam

import android.content.Context
import android.os.Handler
import android.os.Looper
import com.example.coloros17dialer.core.storage.DialerPrefs
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.concurrent.Executors

/**
 * Loads, parses, caches and syncs community Vietnamese Spam & Verified Utility database
 * from a GitHub raw JSON file (`spam_db_vn.json`).
 * Keeps an in-memory snapshot so CallScreeningService always runs in <5ms 100% offline.
 */
object CommunitySpamDbManager {

    const val DEFAULT_DB_URL =
        "https://raw.githubusercontent.com/Huuhuy1994/ColorOS17Dialer/main/spam_db_vn.json"

    private val executor by lazy { Executors.newSingleThreadExecutor() }
    private val mainHandler by lazy { Handler(Looper.getMainLooper()) }

    data class UtilityRule(
        val prefix: String,
        val label: String
    )

    data class SpamPrefixRule(
        val prefix: String,
        val label: String,
        val isHardBlock: Boolean
    )

    data class SpamNumberRule(
        val normalizedNumber: String,
        val label: String,
        val isHardBlock: Boolean,
        val reports: Int
    )

    data class CommunitySpamDb(
        val version: String = "builtin",
        val updatedAt: String = "",
        val verifiedUtilities: List<UtilityRule> = emptyList(),
        val spamPrefixes: List<SpamPrefixRule> = emptyList(),
        val spamNumbers: Map<String, SpamNumberRule> = emptyMap()
    ) {
        val totalSpamRules: Int get() = spamPrefixes.size + spamNumbers.size
    }

    @Volatile
    private var cachedDb: CommunitySpamDb? = null

    fun parseDatabaseJson(jsonText: String): CommunitySpamDb {
        val root = JSONObject(jsonText)
        val version = root.optString("version", "custom").ifBlank { "custom" }
        val updatedAt = root.optString("updated_at", "")

        val utilities = ArrayList<UtilityRule>()
        val uArr = root.optJSONArray("verified_utilities")
        if (uArr != null) {
            for (i in 0 until uArr.length()) {
                val obj = uArr.optJSONObject(i) ?: continue
                val pfx = VietnamesePhoneClassifier.normalizeNumber(obj.optString("prefix", ""))
                val label = obj.optString("label", "").trim()
                if (pfx.length >= 3 && label.isNotEmpty()) {
                    utilities.add(UtilityRule(pfx, label))
                }
            }
        }
        // Sort longest prefix first so exact numbers (e.g. 02871087108 Grab) win unambiguously
        utilities.sortByDescending { it.prefix.length }

        val prefixes = ArrayList<SpamPrefixRule>()
        val pArr = root.optJSONArray("spam_prefixes")
        if (pArr != null) {
            for (i in 0 until pArr.length()) {
                val obj = pArr.optJSONObject(i) ?: continue
                val pfx = VietnamesePhoneClassifier.normalizeNumber(obj.optString("prefix", ""))
                val label = obj.optString("label", "Nghi ngờ làm phiền").trim()
                val sev = obj.optString("severity", "warn").lowercase()
                if (pfx.length >= 3) {
                    prefixes.add(SpamPrefixRule(pfx, label, isHardBlock = (sev == "block" || sev == "scam")))
                }
            }
        }
        prefixes.sortByDescending { it.prefix.length }

        val numbers = LinkedHashMap<String, SpamNumberRule>()
        val nArr = root.optJSONArray("spam_numbers")
        if (nArr != null) {
            for (i in 0 until nArr.length()) {
                val obj = nArr.optJSONObject(i) ?: continue
                val norm = VietnamesePhoneClassifier.normalizeNumber(obj.optString("number", ""))
                val label = obj.optString("label", "Số spam cộng đồng").trim()
                val sev = obj.optString("severity", "block").lowercase()
                val reports = obj.optInt("reports", 100)
                if (norm.length >= 6) {
                    numbers[norm] = SpamNumberRule(norm, label, isHardBlock = (sev == "block" || sev == "scam"), reports = reports)
                }
            }
        }

        return CommunitySpamDb(
            version = version,
            updatedAt = updatedAt,
            verifiedUtilities = utilities,
            spamPrefixes = prefixes,
            spamNumbers = numbers
        )
    }

    fun getActiveDb(context: Context): CommunitySpamDb {
        cachedDb?.let { return it }
        val prefs = DialerPrefs(context)
        val savedJson = prefs.communitySpamDbJson
        if (savedJson.isNotBlank()) {
            try {
                val parsed = parseDatabaseJson(savedJson)
                cachedDb = parsed
                return parsed
            } catch (_: Throwable) {
            }
        }
        // Load bundled asset fallback (`assets/spam_db_vn.json`)
        return try {
            val assetText = context.assets.open("spam_db_vn.json").bufferedReader().use { it.readText() }
            val parsed = parseDatabaseJson(assetText)
            cachedDb = parsed
            parsed
        } catch (_: Throwable) {
            CommunitySpamDb()
        }
    }

    fun sha256Hex(text: String): String =
        MessageDigest.getInstance("SHA-256")
            .digest(text.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }

    fun importFromJsonText(context: Context, jsonText: String): Result<CommunitySpamDb> {
        return try {
            // Integrity guards: reject oversized or absurd payloads and keep
            // the previously synced database untouched on any failure.
            require(jsonText.length in 2..2_000_000) { "Tệp kho spam có kích thước bất thường." }
            val parsed = parseDatabaseJson(jsonText)
            require(parsed.totalSpamRules <= 100_000) { "Kho spam có số luật bất thường." }
            if (parsed.verifiedUtilities.isEmpty() && parsed.totalSpamRules == 0) {
                return Result.failure(IllegalArgumentException("Tệp JSON không chứa dữ liệu đầu số hợp lệ."))
            }
            val prefs = DialerPrefs(context)
            prefs.communitySpamDbJson = jsonText
            prefs.communitySpamDbVersion = parsed.version
            prefs.communitySpamDbSyncedAtMs = System.currentTimeMillis()
            cachedDb = parsed
            Result.success(parsed)
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    fun syncFromGitHub(
        context: Context,
        customUrl: String? = null,
        onResult: (Result<CommunitySpamDb>) -> Unit
    ) {
        val prefs = DialerPrefs(context)
        val targetUrl = (customUrl ?: prefs.communitySpamDbUrl).trim().ifBlank { DEFAULT_DB_URL }
        if (!targetUrl.startsWith("https://")) {
            onResult(Result.failure(IllegalArgumentException("Chỉ đồng bộ kho spam qua HTTPS.")))
            return
        }
        executor.execute {
            try {
                val conn = (URL(targetUrl).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    setRequestProperty("Accept", "application/json, text/plain")
                    connectTimeout = 10000
                    readTimeout = 12000
                    instanceFollowRedirects = true
                }
                val code = conn.responseCode
                if (code !in 200..299) {
                    mainHandler.post { onResult(Result.failure(IllegalStateException("HTTP $code"))) }
                    return@execute
                }
                val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                val res = importFromJsonText(context, body)
                mainHandler.post { onResult(res) }
            } catch (t: Throwable) {
                mainHandler.post { onResult(Result.failure(t)) }
            }
        }
    }
}
