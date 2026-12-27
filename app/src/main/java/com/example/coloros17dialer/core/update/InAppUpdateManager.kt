package com.example.coloros17dialer.core.update

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Handler
import android.os.Looper
import androidx.core.content.FileProvider
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

object InAppUpdateManager {

    const val DEFAULT_REPO = "Huuhuy1994/ColorOS17Dialer"
    private val executor by lazy { Executors.newSingleThreadExecutor() }
    private val mainHandler by lazy { Handler(Looper.getMainLooper()) }

    data class ReleaseInfo(
        val tagName: String,
        val versionCode: Int,
        val apkDownloadUrl: String,
        val releaseNotes: String
    )

    fun parseVersionCodeFromTag(tag: String): Int {
        val clean = tag.trim().removePrefix("v").removePrefix("V")
        val parts = clean.split(".")
        val major = parts.getOrNull(0)?.filter { it.isDigit() }?.toIntOrNull() ?: 1
        val minor = parts.getOrNull(1)?.filter { it.isDigit() }?.toIntOrNull() ?: 0
        val patch = parts.getOrNull(2)?.filter { it.isDigit() }?.toIntOrNull() ?: 0
        return major * 10000 + minor * 100 + patch
    }

    /**
     * So sánh từng thành phần (major.minor.patch) giữa tag bản phát hành và tên phiên bản đang cài.
     * Không dùng versionCode: versionCode của app là 50340 + số build CI, còn
     * parseVersionCodeFromTag cho 5.3.N ra 50300 + N nên hai thang đo lệch nhau 40 đơn vị,
     * và patch >= 100 sẽ tràn sang số minor.
     */
    fun isNewerVersion(remoteTag: String, installedVersionName: String): Boolean {
        fun parts(v: String): List<Int> =
            v.trim().removePrefix("v").removePrefix("V").split(".").map { part ->
                part.filter { it.isDigit() }.toIntOrNull() ?: 0
            }
        val remote = parts(remoteTag)
        val installed = parts(installedVersionName)
        val n = maxOf(remote.size, installed.size, 3)
        for (i in 0 until n) {
            val r = remote.getOrElse(i) { 0 }
            val c = installed.getOrElse(i) { 0 }
            if (r != c) return r > c
        }
        return false
    }

    fun checkLatestRelease(
        repo: String = DEFAULT_REPO,
        onResult: (Result<ReleaseInfo>) -> Unit
    ) {
        executor.execute {
            try {
                val url = URL("https://api.github.com/repos/$repo/releases/latest")
                val conn = (url.openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    setRequestProperty("Accept", "application/vnd.github+json")
                    connectTimeout = 8000
                    readTimeout = 8000
                }
                val code = conn.responseCode
                if (code !in 200..299) {
                    mainHandler.post { onResult(Result.failure(IllegalStateException("HTTP $code"))) }
                    return@execute
                }
                val body = conn.inputStream.bufferedReader().use { it.readText() }
                val json = JSONObject(body)
                val tag = json.optString("tag_name", "v1.0.0")
                val notes = json.optString("body", "")
                val assets = json.optJSONArray("assets")
                var apkUrl = ""
                if (assets != null) {
                    for (i in 0 until assets.length()) {
                        val a = assets.getJSONObject(i)
                        val name = a.optString("name", "")
                        if (name.endsWith("-signed.apk") || name.endsWith(".apk")) {
                            apkUrl = a.optString("browser_download_url", "")
                            if (name.endsWith("-signed.apk")) break
                        }
                    }
                }
                val info = ReleaseInfo(
                    tagName = tag,
                    versionCode = parseVersionCodeFromTag(tag),
                    apkDownloadUrl = apkUrl,
                    releaseNotes = notes
                )
                mainHandler.post { onResult(Result.success(info)) }
            } catch (t: Throwable) {
                mainHandler.post { onResult(Result.failure(t)) }
            }
        }
    }

    fun downloadAndPromptInstall(
        context: Context,
        apkUrl: String,
        onDone: (Boolean, String) -> Unit
    ) {
        if (apkUrl.isBlank()) {
            onDone(false, "Chưa có tệp APK trong bản phát hành này.")
            return
        }
        executor.execute {
            try {
                val outFile = File(context.cacheDir, "coloros17_dialer_update.apk")
                if (outFile.exists()) outFile.delete()
                val conn = (URL(apkUrl).openConnection() as HttpURLConnection).apply {
                    instanceFollowRedirects = true
                    connectTimeout = 15000
                    readTimeout = 30000
                }
                val code = conn.responseCode
                if (code !in 200..299) {
                    mainHandler.post { onDone(false, "Máy chủ trả lỗi $code, chưa tải được bản cập nhật.") }
                    return@execute
                }
                conn.inputStream.use { input ->
                    outFile.outputStream().use { output -> input.copyTo(output) }
                }
                val problem = verifyApk(context, outFile)
                if (problem != null) {
                    outFile.delete()
                    mainHandler.post { onDone(false, problem) }
                    return@execute
                }
                val uri = FileProvider.getUriForFile(
                    context,
                    "${context.packageName}.fileprovider",
                    outFile
                )
                val installIntent = Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(uri, "application/vnd.android.package-archive")
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                mainHandler.post {
                    try {
                        context.startActivity(installIntent)
                        onDone(true, "Đang mở trình cài đặt cập nhật đè...")
                    } catch (_: Throwable) {
                        onDone(false, "Máy không mở được trình cài đặt.")
                    }
                }
            } catch (t: Throwable) {
                mainHandler.post {
                    onDone(false, "Lỗi tải cập nhật: ${t.message}")
                }
            }
        }
    }

    /** Tệp tải về phải đúng ứng dụng này và cùng chữ ký; nếu không, trả về lý do bằng tiếng Việt. */
    private fun verifyApk(context: Context, apk: File): String? {
        val pm = context.packageManager
        @Suppress("DEPRECATION")
        val downloaded = pm.getPackageArchiveInfo(apk.absolutePath, PackageManager.GET_SIGNING_CERTIFICATES)
            ?: return "Tệp cập nhật bị hỏng, hãy thử tải lại."
        if (downloaded.packageName != context.packageName) return "Tệp tải về không phải bản cập nhật của ứng dụng này."
        @Suppress("DEPRECATION")
        val installed = pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
        val newCerts = downloaded.signingInfo?.apkContentsSigners?.toSet() ?: return null
        val oldCerts = installed.signingInfo?.apkContentsSigners?.toSet() ?: return null
        return if (newCerts.any { it in oldCerts }) {
            null
        } else {
            "Bản tải về được ký bằng khóa khác với bản đang cài nên không cài đè được."
        }
    }
}
