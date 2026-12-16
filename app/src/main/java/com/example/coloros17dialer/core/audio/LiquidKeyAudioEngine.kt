package com.example.coloros17dialer.core.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.media.ToneGenerator
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import com.example.coloros17dialer.core.storage.DialerPrefs
import java.util.concurrent.Executors
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

/**
 * Low-latency Liquid Glass Keypad Audio & Custom Haptics Engine.
 * Supports 3 modes:
 * - GLASS_DROP:   Synthesized 34ms harmonic crystal droplet chime (pentatonic pitch per key!)
 * - CLASSIC_DTMF: Standard telephony DTMF tone via ToneGenerator
 * - SILENT_HAPTIC: Zero sound, crisp scaled haptic pulse only
 */
object LiquidKeyAudioEngine {

    enum class KeyAudioMode(val id: String, val label: String) {
        GLASS_DROP("glass_drop", "Giọt nước Kính"),
        CLASSIC_DTMF("dtmf", "DTMF cổ điển"),
        SILENT_HAPTIC("silent", "Im lặng");

        companion object {
            fun fromId(id: String?): KeyAudioMode =
                entries.firstOrNull { it.id == id } ?: GLASS_DROP
        }
    }

    private val audioExec = Executors.newSingleThreadExecutor()
    private val pcmCache = HashMap<Char, ShortArray>()
    private var toneGen: ToneGenerator? = null

    private val keyFreqMap = mapOf(
        '1' to 523.25, '2' to 587.33, '3' to 659.25,
        '4' to 698.46, '5' to 783.99, '6' to 880.00,
        '7' to 987.77, '8' to 1046.50, '9' to 1174.66,
        '*' to 440.00, '0' to 493.88, '#' to 1318.51
    )

    private val dtmfMap = mapOf(
        '1' to ToneGenerator.TONE_DTMF_1, '2' to ToneGenerator.TONE_DTMF_2, '3' to ToneGenerator.TONE_DTMF_3,
        '4' to ToneGenerator.TONE_DTMF_4, '5' to ToneGenerator.TONE_DTMF_5, '6' to ToneGenerator.TONE_DTMF_6,
        '7' to ToneGenerator.TONE_DTMF_7, '8' to ToneGenerator.TONE_DTMF_8, '9' to ToneGenerator.TONE_DTMF_9,
        '*' to ToneGenerator.TONE_DTMF_S, '0' to ToneGenerator.TONE_DTMF_0, '#' to ToneGenerator.TONE_DTMF_P
    )

    fun playKeyFeedback(context: Context, prefs: DialerPrefs, digit: Char) {
        triggerScaledHaptic(context, prefs.hapticStrengthPct)
        val mode = KeyAudioMode.fromId(prefs.keyAudioModeId)
        if (mode == KeyAudioMode.SILENT_HAPTIC) return

        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        if (am != null && am.ringerMode != AudioManager.RINGER_MODE_NORMAL) return

        when (mode) {
            KeyAudioMode.CLASSIC_DTMF -> {
                val tone = dtmfMap[digit] ?: ToneGenerator.TONE_DTMF_0
                audioExec.execute {
                    try {
                        if (toneGen == null) {
                            toneGen = ToneGenerator(AudioManager.STREAM_DTMF, 48)
                        }
                        toneGen?.startTone(tone, 65)
                    } catch (_: Throwable) {
                    }
                }
            }
            KeyAudioMode.GLASS_DROP -> {
                audioExec.execute {
                    playGlassDropletPcm(digit)
                }
            }
            KeyAudioMode.SILENT_HAPTIC -> Unit
        }
    }

    fun triggerScaledHaptic(context: Context, strengthPct: Int, baseDurationMs: Long = 11L) {
        val pct = strengthPct.coerceIn(0, 100)
        if (pct == 0) return
        val amp = ((pct / 100f) * 210f).toInt().coerceIn(18, 255)
        try {
            val vib = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                (context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            }
            vib?.vibrate(VibrationEffect.createOneShot(baseDurationMs, amp))
        } catch (_: Throwable) {
        }
    }

    private fun buildDropletSamples(digit: Char): ShortArray {
        val sampleRate = 24000
        val count = (sampleRate * 0.036).toInt()
        val f0 = keyFreqMap[digit] ?: 720.0
        val out = ShortArray(count)
        for (i in 0 until count) {
            val t = i.toDouble() / sampleRate
            // Gentle upward crystal chirp + fast exponential decay
            val freq = f0 * (1.0 + 0.14 * (t / 0.036))
            val env = sin(PI * (t / 0.004).coerceAtMost(1.0) * 0.5) * exp(-t * 95.0)
            val s = (sin(2.0 * PI * freq * t) * 0.72 + sin(2.0 * PI * freq * 2.02 * t) * 0.28) * env
            out[i] = (s * 9200.0).toInt().coerceIn(-32767, 32767).toShort()
        }
        return out
    }

    private fun playGlassDropletPcm(digit: Char) {
        try {
            val samples = synchronized(pcmCache) {
                pcmCache.getOrPut(digit) { buildDropletSamples(digit) }
            }
            val minBuf = AudioTrack.getMinBufferSize(
                24000,
                AudioFormat.CHANNEL_OUT_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            ).coerceAtLeast(samples.size * 2)
            val track = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setSampleRate(24000)
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setBufferSizeInBytes(minBuf)
                .setTransferMode(AudioTrack.MODE_STATIC)
                .build()
            track.write(samples, 0, samples.size)
            track.play()
            Thread.sleep(42L)
            track.stop()
            track.release()
        } catch (_: Throwable) {
        }
    }
}
