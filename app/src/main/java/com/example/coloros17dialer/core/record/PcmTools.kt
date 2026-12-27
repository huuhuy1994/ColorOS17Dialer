package com.example.coloros17dialer.core.record

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** Định dạng âm thanh dùng chung cho mọi nguồn ghi: 16 kHz, một kênh, 16 bit. */
const val RECORD_SAMPLE_RATE = 16_000

/**
 * Tự nâng tiếng nhỏ lên mức dễ nghe và giữ tiếng to không bị vỡ.
 * Nâng chậm, hạ nhanh; tiếng nền rất nhỏ thì không nâng để tránh nghe xì xì.
 */
class VoiceLeveler(private val maxGain: Float) {
    private var gain = 1f

    fun process(buf: ShortArray, count: Int) {
        var peak = 0
        for (i in 0 until count) peak = max(peak, abs(buf[i].toInt()))
        if (peak > NOISE_FLOOR) {
            val wanted = (TARGET_PEAK / peak).coerceIn(1f, maxGain)
            gain += (wanted - gain) * if (wanted < gain) 0.6f else 0.04f
        }
        // Không để gain hiện tại đẩy đỉnh của chính khung này vượt ngưỡng.
        val safe = if (peak > 0) min(gain, LIMIT_PEAK / peak) else gain
        val applied = max(safe, 1f)
        if (applied == 1f) return
        for (i in 0 until count) {
            buf[i] = (buf[i] * applied).toInt()
                .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
    }

    private companion object {
        const val TARGET_PEAK = 18_000f
        const val LIMIT_PEAK = 30_000f
        const val NOISE_FLOOR = 220
    }
}

/** Nhận biết trường hợp hệ thống chặn thu: khi đó mọi mẫu đều đúng bằng 0. */
class SilenceWatch(private val sampleRate: Int = RECORD_SAMPLE_RATE) {
    private var samples = 0L

    var heardAnything = false
        private set

    val elapsedMs: Long get() = samples * 1000L / sampleRate

    fun add(buf: ShortArray, count: Int) {
        samples += count
        if (heardAnything) return
        for (i in 0 until count) {
            if (buf[i].toInt() != 0) {
                heardAnything = true
                return
            }
        }
    }

    fun reset() {
        samples = 0L
        heardAnything = false
    }
}
