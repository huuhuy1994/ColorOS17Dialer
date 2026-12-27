package com.example.coloros17dialer.core.record

import android.annotation.SuppressLint
import android.content.AttributionSource
import android.content.Context
import android.content.ContextWrapper
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Binder
import android.os.Build
import android.os.Parcel
import android.os.ParcelFileDescriptor
import android.os.Parcelable
import androidx.annotation.RequiresApi
import kotlin.system.exitProcess

/**
 * Chạy trong tiến trình riêng do Shizuku tạo, với quyền "shell" của Android. Quyền này được phép thu
 * nguồn VOICE_CALL (tiếng của cả hai bên), điều mà ứng dụng thường không làm được.
 *
 * Tiến trình này chỉ thu và đẩy PCM thô qua ống dẫn; việc nén và lưu tệp do ứng dụng làm.
 * Cách khai báo gói "com.android.shell" cho AudioRecord giống dự án scrcpy (Apache-2.0).
 *
 * Shizuku tạo lớp này bằng tên nên không được đổi tên khi thu gọn mã (xem proguard-rules.pro).
 */
class CallAudioShellService : Binder {
    private val baseContext: Context?
    private var capture: Capture? = null

    constructor() : super() {
        baseContext = null
    }

    constructor(context: Context) : super() {
        baseContext = context
    }

    override fun onTransact(code: Int, data: Parcel, reply: Parcel?, flags: Int): Boolean {
        when (code) {
            TX_DESTROY -> {
                stopCapture()
                exitProcess(0)
            }
            TX_START -> {
                data.enforceInterface(DESCRIPTOR)
                val readEnd = startCapture()
                if (reply != null) {
                    reply.writeNoException()
                    if (readEnd == null) {
                        reply.writeInt(0)
                    } else {
                        reply.writeInt(1)
                        readEnd.writeToParcel(reply, Parcelable.PARCELABLE_WRITE_RETURN_VALUE)
                    }
                }
                return true
            }
            TX_STOP -> {
                data.enforceInterface(DESCRIPTOR)
                stopCapture()
                reply?.writeNoException()
                return true
            }
        }
        return super.onTransact(code, data, reply, flags)
    }

    @Synchronized
    private fun startCapture(): ParcelFileDescriptor? {
        stopCapture()
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return null
        val record = try {
            openVoiceCall()
        } catch (_: Throwable) {
            null
        } ?: return null
        return try {
            val pipe = ParcelFileDescriptor.createPipe()
            capture = Capture(record, pipe[1]).also { it.start() }
            pipe[0]
        } catch (_: Throwable) {
            record.release()
            null
        }
    }

    @Synchronized
    private fun stopCapture() {
        capture?.running = false
        capture = null
    }

    @RequiresApi(Build.VERSION_CODES.S)
    @SuppressLint("MissingPermission")
    private fun openVoiceCall(): AudioRecord? {
        val record = AudioRecord.Builder()
            .setContext(ShellContext(baseContext ?: return null))
            .setAudioSource(MediaRecorder.AudioSource.VOICE_CALL)
            .setAudioFormat(recordFormat())
            .setBufferSizeInBytes(recordBufferBytes())
            .build()
        return try {
            check(record.state == AudioRecord.STATE_INITIALIZED)
            record.startRecording()
            check(record.recordingState == AudioRecord.RECORDSTATE_RECORDING)
            record
        } catch (_: Throwable) {
            record.release()
            null
        }
    }

    private class Capture(
        private val record: AudioRecord,
        private val writeEnd: ParcelFileDescriptor
    ) : Thread("call-audio-capture") {
        @Volatile
        var running = true

        override fun run() {
            val buf = ByteArray(1280)
            try {
                ParcelFileDescriptor.AutoCloseOutputStream(writeEnd).use { out ->
                    while (running) {
                        val n = record.read(buf, 0, buf.size)
                        if (n < 0) break
                        if (n > 0) out.write(buf, 0, n)
                    }
                }
            } catch (_: Throwable) {
                // Ứng dụng đã đóng đầu đọc.
            } finally {
                try {
                    record.stop()
                } catch (_: Throwable) {
                }
                record.release()
            }
        }
    }

    /** AudioRecord phải khai đúng gói của người dùng hệ thống đang chạy tiến trình (shell). */
    @RequiresApi(Build.VERSION_CODES.S)
    private class ShellContext(base: Context) : ContextWrapper(base) {
        override fun getPackageName(): String = SHELL_PACKAGE

        override fun getOpPackageName(): String = SHELL_PACKAGE

        override fun getAttributionSource(): AttributionSource =
            AttributionSource.Builder(android.os.Process.myUid()).setPackageName(SHELL_PACKAGE).build()

        override fun getApplicationContext(): Context = this
    }

    companion object {
        const val DESCRIPTOR = "com.example.coloros17dialer.CallAudioShellService"
        const val TX_START = 1
        const val TX_STOP = 2

        /** Mã Shizuku dùng để yêu cầu dịch vụ tự kết thúc. */
        private const val TX_DESTROY = 16777115
        private const val SHELL_PACKAGE = "com.android.shell"
    }
}
