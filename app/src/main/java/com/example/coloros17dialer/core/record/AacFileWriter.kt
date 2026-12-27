package com.example.coloros17dialer.core.record

import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import java.io.File
import java.nio.ByteOrder

/** Nén PCM 16 bit một kênh thành tệp AAC/M4A. Chỉ dùng trên một luồng. */
class AacFileWriter(file: File, private val sampleRate: Int = RECORD_SAMPLE_RATE) {

    private val codec: MediaCodec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
    private val muxer: MediaMuxer
    private val info = MediaCodec.BufferInfo()
    private var track = -1
    private var muxerStarted = false
    private var samplesIn = 0L

    val durationMs: Long get() = samplesIn * 1000L / sampleRate

    init {
        try {
            val format = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, sampleRate, 1).apply {
                setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
                setInteger(MediaFormat.KEY_BIT_RATE, BIT_RATE)
                setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16 * 1024)
            }
            codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            codec.start()
            muxer = MediaMuxer(file.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        } catch (t: Throwable) {
            codec.release()
            throw t
        }
    }

    fun write(buf: ShortArray, count: Int) {
        var offset = 0
        var idle = 0
        while (offset < count) {
            val index = codec.dequeueInputBuffer(TIMEOUT_US)
            if (index < 0) {
                drain(untilEnd = false)
                if (++idle > MAX_IDLE) throw IllegalStateException("encoder stalled")
                continue
            }
            idle = 0
            val input = codec.getInputBuffer(index) ?: throw IllegalStateException("no input buffer")
            input.clear()
            input.order(ByteOrder.nativeOrder())
            val n = minOf(count - offset, input.remaining() / 2)
            input.asShortBuffer().put(buf, offset, n)
            codec.queueInputBuffer(index, 0, n * 2, samplesIn * 1_000_000L / sampleRate, 0)
            samplesIn += n
            offset += n
            drain(untilEnd = false)
        }
    }

    /** Kết thúc tệp. Trả về true nếu tệp có âm thanh và đóng đúng cách. */
    fun finish(): Boolean {
        var ok = false
        try {
            var tries = 0
            while (tries++ < MAX_IDLE) {
                val index = codec.dequeueInputBuffer(TIMEOUT_US)
                if (index >= 0) {
                    codec.queueInputBuffer(
                        index, 0, 0, samplesIn * 1_000_000L / sampleRate,
                        MediaCodec.BUFFER_FLAG_END_OF_STREAM
                    )
                    drain(untilEnd = true)
                    break
                }
                drain(untilEnd = false)
            }
            ok = muxerStarted
        } catch (_: Throwable) {
            ok = muxerStarted
        } finally {
            release { codec.stop() }
            release { codec.release() }
            if (muxerStarted) {
                try {
                    muxer.stop()
                } catch (_: Throwable) {
                    ok = false
                }
            }
            release { muxer.release() }
        }
        return ok
    }

    private fun drain(untilEnd: Boolean) {
        var idle = 0
        while (true) {
            val index = codec.dequeueOutputBuffer(info, if (untilEnd) TIMEOUT_US else 0L)
            when {
                index == MediaCodec.INFO_TRY_AGAIN_LATER -> {
                    if (!untilEnd || ++idle > MAX_IDLE) return
                }
                index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                    if (!muxerStarted) {
                        track = muxer.addTrack(codec.outputFormat)
                        muxer.start()
                        muxerStarted = true
                    }
                }
                index >= 0 -> {
                    val out = codec.getOutputBuffer(index)
                    val isConfig = info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0
                    if (out != null && info.size > 0 && muxerStarted && !isConfig) {
                        out.position(info.offset)
                        out.limit(info.offset + info.size)
                        muxer.writeSampleData(track, out, info)
                    }
                    val ended = info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
                    codec.releaseOutputBuffer(index, false)
                    if (ended) return
                }
            }
        }
    }

    private inline fun release(block: () -> Unit) {
        try {
            block()
        } catch (_: Throwable) {
        }
    }

    private companion object {
        const val BIT_RATE = 48_000
        const val TIMEOUT_US = 10_000L
        const val MAX_IDLE = 200
    }
}
