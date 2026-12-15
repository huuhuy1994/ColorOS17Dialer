package com.example.coloros17dialer.core.voice

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.speech.tts.TextToSpeech
import com.example.coloros17dialer.core.model.CallerAssessment
import com.example.coloros17dialer.core.model.CallerTrustLevel
import java.util.Locale

/**
 * Offline Vietnamese TTS Caller Name & Spam Warning Announcer.
 * Defaults to headset/Bluetooth-only mode for privacy while riding a motorbike or wearing earbuds.
 */
object CallerVoiceAnnouncer {

    private var tts: TextToSpeech? = null
    @Volatile
    private var isReady = false
    private var pendingText: String? = null

    fun buildAnnouncementText(assessment: CallerAssessment): String {
        return when (assessment.trustLevel) {
            CallerTrustLevel.CONTACT ->
                "${assessment.categoryLabel} đang gọi đến"
            CallerTrustLevel.VERIFIED_UTILITY -> {
                val cleanLabel = assessment.categoryLabel.removePrefix("Đã xác minh · ").trim()
                "Cuộc gọi xác minh từ $cleanLabel"
            }
            CallerTrustLevel.SUSPICIOUS_ANNOY ->
                "Cảnh báo cuộc gọi nghi ngờ làm phiền, ${assessment.categoryLabel}"
            CallerTrustLevel.SCAM_BLOCKED ->
                "Cảnh báo số nguy hiểm hoặc lừa đảo"
            CallerTrustLevel.NEUTRAL_UNKNOWN -> {
                val tail = assessment.normalizedNumber.takeLast(4).toCharArray().joinToString(" ")
                if (tail.isNotEmpty()) "Số lạ gọi đến, bốn số cuối là $tail" else "Có cuộc gọi đến từ số lạ"
            }
        }
    }

    fun isHeadsetOrBluetoothConnected(context: Context): Boolean {
        return try {
            val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return false
            val outputs = am.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
            outputs.any { dev ->
                when (dev.type) {
                    AudioDeviceInfo.TYPE_WIRED_HEADSET,
                    AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
                    AudioDeviceInfo.TYPE_BLUETOOTH_SCO,
                    AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
                    AudioDeviceInfo.TYPE_USB_HEADSET -> true
                    else -> Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                        dev.type == AudioDeviceInfo.TYPE_BLE_HEADSET
                }
            }
        } catch (_: Throwable) {
            false
        }
    }

    fun announceIncoming(
        context: Context,
        assessment: CallerAssessment,
        enabled: Boolean,
        headsetOnly: Boolean
    ) {
        if (!enabled) return
        if (headsetOnly && !isHeadsetOrBluetoothConnected(context)) return

        val spoken = buildAnnouncementText(assessment)
        if (isReady && tts != null) {
            speakNow(spoken)
            return
        }
        pendingText = spoken
        if (tts == null) {
            tts = TextToSpeech(context.applicationContext) { status ->
                if (status == TextToSpeech.SUCCESS) {
                    isReady = true
                    tts?.let { engine ->
                        val vi = Locale.forLanguageTag("vi-VN")
                        val res = engine.setLanguage(vi)
                        if (res == TextToSpeech.LANG_MISSING_DATA || res == TextToSpeech.LANG_NOT_SUPPORTED) {
                            engine.setLanguage(Locale.getDefault())
                        }
                        engine.setSpeechRate(1.02f)
                        engine.setAudioAttributes(
                            AudioAttributes.Builder()
                                .setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
                                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                                .build()
                        )
                    }
                    pendingText?.let { msg ->
                        pendingText = null
                        speakNow(msg)
                    }
                }
            }
        }
    }

    private fun speakNow(text: String) {
        try {
            tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "coloros17_caller_announce")
        } catch (_: Throwable) {
        }
    }

    fun stop() {
        pendingText = null
        try {
            tts?.stop()
        } catch (_: Throwable) {
        }
    }
}
