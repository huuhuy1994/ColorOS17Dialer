package com.example.coloros17dialer.core.util

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import com.example.coloros17dialer.core.spam.VietnamesePhoneClassifier

/**
 * 1-Tap Zalo & Quick SMS bridge for Vietnamese phone numbers.
 */
object ZaloLauncher {

    fun buildZaloUrl(rawNumber: String?): String? {
        val norm = VietnamesePhoneClassifier.normalizeNumber(rawNumber)
        val digitsOnly = norm.filter { it.isDigit() }
        if (digitsOnly.length < 8) return null
        return "https://zalo.me/$digitsOnly"
    }

    fun openZaloChat(context: Context, rawNumber: String?): Boolean {
        val url = buildZaloUrl(rawNumber)
        if (url == null) {
            Toast.makeText(context, "Số điện thoại không hợp lệ để mở Zalo.", Toast.LENGTH_SHORT).show()
            return false
        }
        val uri = Uri.parse(url)
        // 1. Try opening directly inside Zalo app (supports ColorOS standard & cloned Zalo)
        try {
            val zaloIntent = Intent(Intent.ACTION_VIEW, uri).apply {
                setPackage("com.zing.zalo")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(zaloIntent)
            return true
        } catch (_: Throwable) {
        }
        // 2. Fallback to system link handler / browser
        return try {
            val fallback = Intent(Intent.ACTION_VIEW, uri).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(fallback)
            true
        } catch (_: Throwable) {
            Toast.makeText(context, "Không tìm thấy ứng dụng Zalo trên thiết bị.", Toast.LENGTH_SHORT).show()
            false
        }
    }

    fun openSmsComposer(context: Context, rawNumber: String?, prefillBody: String = ""): Boolean {
        val norm = VietnamesePhoneClassifier.normalizeNumber(rawNumber)
        if (norm.isEmpty()) return false
        return try {
            val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:$norm")).apply {
                if (prefillBody.isNotEmpty()) putExtra("sms_body", prefillBody)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true
        } catch (_: Throwable) {
            false
        }
    }
}
