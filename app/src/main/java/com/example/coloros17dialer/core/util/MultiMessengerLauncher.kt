package com.example.coloros17dialer.core.util

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.core.content.FileProvider
import com.example.coloros17dialer.core.spam.VietnamesePhoneClassifier
import java.io.File

/**
 * Smart Multi-Messenger & vCard Contact Sharing Bridge.
 * Automatically detects installed messengers (Zalo, Telegram, WhatsApp) and builds exact
 * international E.164 / local deep links + RFC-2426 .vcf vCard sharing via FileProvider.
 */
object MultiMessengerLauncher {

    enum class Platform(val id: String, val label: String, val packages: List<String>) {
        ZALO("zalo", "Zalo", listOf("com.zing.zalo")),
        TELEGRAM("telegram", "Telegram", listOf("org.telegram.messenger", "org.telegram.messenger.web")),
        WHATSAPP("whatsapp", "WhatsApp", listOf("com.whatsapp", "com.whatsapp.w4b"))
    }

    fun toE164DigitsNoPlus(rawNumber: String?): String? {
        val norm = VietnamesePhoneClassifier.normalizeNumber(rawNumber)
        if (norm.isEmpty()) return null
        val digits = norm.filter { it.isDigit() }
        if (digits.length < 8) return null
        return when {
            norm.startsWith("+") -> digits
            digits.startsWith("0") -> "84" + digits.substring(1)
            else -> digits
        }
    }

    fun buildChatUrl(platform: Platform, rawNumber: String?): String? {
        return when (platform) {
            Platform.ZALO -> ZaloLauncher.buildZaloUrl(rawNumber)
            Platform.TELEGRAM -> toE164DigitsNoPlus(rawNumber)?.let { "https://t.me/+$it" }
            Platform.WHATSAPP -> toE164DigitsNoPlus(rawNumber)?.let { "https://wa.me/$it" }
        }
    }

    fun isInstalled(context: Context, platform: Platform): Boolean {
        val pm = context.packageManager
        return platform.packages.any { pkg ->
            try {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(pkg, 0)
                true
            } catch (_: Throwable) {
                false
            }
        }
    }

    fun getAvailablePlatforms(context: Context): List<Platform> {
        val installed = Platform.entries.filter { isInstalled(context, it) }
        return if (installed.isEmpty()) listOf(Platform.ZALO) else installed
    }

    fun openChat(context: Context, platform: Platform, rawNumber: String?): Boolean {
        if (platform == Platform.ZALO) return ZaloLauncher.openZaloChat(context, rawNumber)
        val url = buildChatUrl(platform, rawNumber)
        if (url == null) {
            Toast.makeText(context, "Số điện thoại không hợp lệ để mở ${platform.label}.", Toast.LENGTH_SHORT).show()
            return false
        }
        val uri = Uri.parse(url)
        for (pkg in platform.packages) {
            try {
                context.startActivity(Intent(Intent.ACTION_VIEW, uri).apply {
                    setPackage(pkg)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                })
                return true
            } catch (_: Throwable) {
            }
        }
        return try {
            context.startActivity(Intent(Intent.ACTION_VIEW, uri).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            })
            true
        } catch (_: Throwable) {
            Toast.makeText(context, "Không mở được ${platform.label}.", Toast.LENGTH_SHORT).show()
            false
        }
    }

    fun buildVCardContent(name: String, rawNumber: String, note: String = ""): String {
        val cleanName = name.replace("\n", " ").trim().ifBlank { rawNumber }
        val cleanPhone = rawNumber.trim()
        val cleanNote = note.replace("\n", " ").trim()
        return buildString {
            append("BEGIN:VCARD\r\n")
            append("VERSION:3.0\r\n")
            append("FN:").append(cleanName).append("\r\n")
            append("TEL;TYPE=CELL:").append(cleanPhone).append("\r\n")
            if (cleanNote.isNotEmpty()) {
                append("NOTE:").append(cleanNote).append("\r\n")
            }
            append("END:VCARD\r\n")
        }
    }

    fun shareContactCard(context: Context, name: String, rawNumber: String, note: String = "") {
        val vcfText = buildVCardContent(name, rawNumber, note)
        val summaryText = buildString {
            append(name.ifBlank { rawNumber })
            append(" · ")
            append(VietnamesePhoneClassifier.formatDisplayNumber(rawNumber))
            if (note.isNotBlank()) append("\nGhi chú: $note")
        }
        try {
            val dir = File(context.cacheDir, "shared_vcards").apply { mkdirs() }
            val safeFile = File(dir, "contact_${rawNumber.filter { it.isDigit() }.takeLast(10).ifEmpty { "card" }}.vcf")
            safeFile.writeText(vcfText, Charsets.UTF_8)
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", safeFile)
            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = "text/x-vcard"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_TEXT, summaryText)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(Intent.createChooser(shareIntent, "Chia sẻ danh thiếp $name"))
        } catch (_: Throwable) {
            try {
                val txtIntent = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, summaryText)
                }
                context.startActivity(Intent.createChooser(txtIntent, "Chia sẻ thông tin $name"))
            } catch (_: Throwable) {
            }
        }
    }
}
