package com.example.coloros17dialer.core.record

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder

/** Nguồn âm thanh PCM 16 kHz, một kênh. Mọi hàm được gọi từ luồng ghi âm. */
interface PcmSource {
    /** true: thu thẳng tiếng cuộc gọi (đủ hai bên). false: thu qua mic. */
    val twoWay: Boolean

    fun open(): Boolean

    /** Số mẫu đọc được; 0 nếu chưa có dữ liệu; số âm nếu nguồn đã ngắt. */
    fun read(buf: ShortArray): Int

    /** Hệ thống báo đang chặn tiếng của ứng dụng này. */
    fun isSilencedBySystem(): Boolean = false

    fun close()
}

internal fun recordFormat(): AudioFormat = AudioFormat.Builder()
    .setSampleRate(RECORD_SAMPLE_RATE)
    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
    .setChannelMask(AudioFormat.CHANNEL_IN_MONO)
    .build()

internal fun recordBufferBytes(): Int {
    val min = AudioRecord.getMinBufferSize(
        RECORD_SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT
    )
    return maxOf(min * 4, RECORD_SAMPLE_RATE)
}

/**
 * Ghi bằng mic. Trong cuộc gọi, Android chỉ cho ứng dụng có dịch vụ trợ năng đang bật thu mic,
 * và chỉ với nguồn VOICE_RECOGNITION.
 */
class MicPcmSource : PcmSource {
    override val twoWay = false
    private var record: AudioRecord? = null

    @SuppressLint("MissingPermission")
    override fun open(): Boolean {
        val r = try {
            AudioRecord.Builder()
                .setAudioSource(MediaRecorder.AudioSource.VOICE_RECOGNITION)
                .setAudioFormat(recordFormat())
                .setBufferSizeInBytes(recordBufferBytes())
                .build()
        } catch (_: Throwable) {
            return false
        }
        return try {
            check(r.state == AudioRecord.STATE_INITIALIZED)
            r.startRecording()
            check(r.recordingState == AudioRecord.RECORDSTATE_RECORDING)
            record = r
            true
        } catch (_: Throwable) {
            r.release()
            false
        }
    }

    override fun read(buf: ShortArray): Int = record?.read(buf, 0, buf.size) ?: -1

    override fun isSilencedBySystem(): Boolean = try {
        record?.activeRecordingConfiguration?.isClientSilenced == true
    } catch (_: Throwable) {
        false
    }

    override fun close() {
        val r = record ?: return
        record = null
        try {
            r.stop()
        } catch (_: Throwable) {
        }
        r.release()
    }
}
