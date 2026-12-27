package com.example.coloros17dialer.core.record

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Parcel
import android.os.ParcelFileDescriptor
import android.os.Process
import android.os.SystemClock
import android.system.ErrnoException
import android.system.Os
import android.system.OsConstants
import android.system.StructPollfd
import rikka.shizuku.Shizuku
import java.io.FileDescriptor
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * Nối với ứng dụng Shizuku (nếu người dùng cài) để ghi âm hai chiều.
 * Mọi lời gọi đều được bọc lỗi: thiếu Shizuku thì app vẫn chạy bình thường.
 */
object ShizukuBridge {
    const val PACKAGE = "moe.shizuku.privileged.api"
    private const val REQUEST_CODE = 4107
    private const val TAG = "call-audio"

    enum class State { UNSUPPORTED, NOT_INSTALLED, NOT_RUNNING, NOT_GRANTED, READY }

    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile
    private var service: IBinder? = null
    private var pending: CountDownLatch? = null
    private var pendingCallback: (() -> Unit)? = null

    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
            service = binder
            synchronized(this@ShizukuBridge) { pending }?.countDown()
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            service = null
        }
    }

    private val permissionListener = Shizuku.OnRequestPermissionResultListener { code, _ ->
        if (code == REQUEST_CODE) {
            val cb = pendingCallback
            pendingCallback = null
            cb?.invoke()
        }
    }

    fun state(context: Context): State {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return State.UNSUPPORTED
        return try {
            when {
                Shizuku.pingBinder() ->
                    if (Shizuku.isPreV11()) {
                        State.UNSUPPORTED
                    } else if (Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED) {
                        State.READY
                    } else {
                        State.NOT_GRANTED
                    }
                isInstalled(context) -> State.NOT_RUNNING
                else -> State.NOT_INSTALLED
            }
        } catch (_: Throwable) {
            if (isInstalled(context)) State.NOT_RUNNING else State.NOT_INSTALLED
        }
    }

    fun isInstalled(context: Context): Boolean = try {
        context.packageManager.getPackageInfo(PACKAGE, 0)
        true
    } catch (_: Throwable) {
        false
    }

    fun launchApp(context: Context): Boolean = try {
        val intent = context.packageManager.getLaunchIntentForPackage(PACKAGE)
        if (intent == null) {
            false
        } else {
            context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            true
        }
    } catch (_: Throwable) {
        false
    }

    /** Hiện hộp thoại xin quyền của Shizuku; [onResult] chạy trên luồng chính. */
    fun requestPermission(onResult: () -> Unit): Boolean = try {
        Shizuku.removeRequestPermissionResultListener(permissionListener)
        Shizuku.addRequestPermissionResultListener(permissionListener)
        pendingCallback = onResult
        Shizuku.requestPermission(REQUEST_CODE)
        true
    } catch (_: Throwable) {
        pendingCallback = null
        false
    }

    /** Khởi động sẵn tiến trình thu khi có cuộc gọi để lúc bấm ghi không mất những giây đầu. */
    fun prewarm(context: Context) {
        if (service?.isBinderAlive == true || state(context) != State.READY) return
        try {
            Shizuku.bindUserService(serviceArgs(context), connection)
        } catch (_: Throwable) {
        }
    }

    fun shutdown(context: Context) {
        if (service == null) return
        service = null
        try {
            Shizuku.unbindUserService(serviceArgs(context), connection, true)
        } catch (_: Throwable) {
        }
    }

    private fun serviceArgs(context: Context): Shizuku.UserServiceArgs {
        val version = try {
            @Suppress("DEPRECATION")
            context.packageManager.getPackageInfo(context.packageName, 0).versionCode
        } catch (_: Throwable) {
            1
        }
        return Shizuku.UserServiceArgs(ComponentName(context.packageName, CallAudioShellService::class.java.name))
            .daemon(false)
            .processNameSuffix("call_audio")
            .tag(TAG)
            .version(version)
    }

    /** Chờ tiến trình thu sẵn sàng. Chỉ gọi từ luồng nền. */
    private fun awaitService(context: Context, timeoutMs: Long): IBinder? {
        service?.takeIf { it.isBinderAlive }?.let { return it }
        // Chỉ khi tiến trình của app vừa khởi động mới cần chờ Shizuku gửi kết nối sang.
        // Shizuku không chạy thì bỏ qua ngay để không mất những giây đầu của bản ghi bằng mic.
        val now = SystemClock.elapsedRealtime()
        val deadline = minOf(now + BINDER_WAIT_MS, Process.getStartElapsedRealtime() + PROCESS_WARMUP_MS)
        while (state(context) == State.NOT_RUNNING && SystemClock.elapsedRealtime() < deadline) {
            SystemClock.sleep(60L)
        }
        if (state(context) != State.READY) return null
        val latch = CountDownLatch(1)
        synchronized(this) { pending = latch }
        mainHandler.post {
            try {
                Shizuku.bindUserService(serviceArgs(context), connection)
            } catch (_: Throwable) {
                latch.countDown()
            }
        }
        latch.await(timeoutMs, TimeUnit.MILLISECONDS)
        synchronized(this) { pending = null }
        return service?.takeIf { it.isBinderAlive }
    }

    /** Nguồn thu tiếng cuộc gọi hai chiều qua Shizuku. */
    class CallAudioSource(private val context: Context) : PcmSource {
        override val twoWay = true
        private var binder: IBinder? = null
        private var pfd: ParcelFileDescriptor? = null
        private val bytes = ByteBuffer.allocate(4096).order(ByteOrder.LITTLE_ENDIAN)

        override fun open(): Boolean {
            val b = awaitService(context, SERVICE_WAIT_MS) ?: return false
            val data = Parcel.obtain()
            val reply = Parcel.obtain()
            return try {
                data.writeInterfaceToken(CallAudioShellService.DESCRIPTOR)
                if (!b.transact(CallAudioShellService.TX_START, data, reply, 0)) return false
                reply.readException()
                if (reply.readInt() != 1) return false
                pfd = ParcelFileDescriptor.CREATOR.createFromParcel(reply)
                binder = b
                true
            } catch (_: Throwable) {
                false
            } finally {
                data.recycle()
                reply.recycle()
            }
        }

        override fun read(buf: ShortArray): Int {
            val fd: FileDescriptor = pfd?.fileDescriptor ?: return -1
            return try {
                val poll = StructPollfd().apply {
                    this.fd = fd
                    events = OsConstants.POLLIN.toShort()
                }
                // Chờ có hạn để luồng ghi không bao giờ bị treo nếu tiến trình kia dừng.
                if (Os.poll(arrayOf(poll), POLL_MS) <= 0) return 0
                val want = minOf(buf.size * 2, bytes.capacity()) - bytes.position()
                val n = Os.read(fd, bytes.array(), bytes.position(), want)
                if (n <= 0) return -1
                bytes.position(bytes.position() + n)
                bytes.flip()
                val samples = bytes.remaining() / 2
                bytes.asShortBuffer().get(buf, 0, samples)
                bytes.position(samples * 2)
                bytes.compact()
                samples
            } catch (e: ErrnoException) {
                if (e.errno == OsConstants.EINTR || e.errno == OsConstants.EAGAIN) 0 else -1
            } catch (_: Throwable) {
                -1
            }
        }

        override fun close() {
            val b = binder
            binder = null
            if (b != null && b.isBinderAlive) {
                val data = Parcel.obtain()
                val reply = Parcel.obtain()
                try {
                    data.writeInterfaceToken(CallAudioShellService.DESCRIPTOR)
                    b.transact(CallAudioShellService.TX_STOP, data, reply, 0)
                } catch (_: Throwable) {
                } finally {
                    data.recycle()
                    reply.recycle()
                }
            }
            try {
                pfd?.close()
            } catch (_: Throwable) {
            }
            pfd = null
        }
    }

    private const val BINDER_WAIT_MS = 1_200L
    private const val PROCESS_WARMUP_MS = 5_000L
    private const val SERVICE_WAIT_MS = 5_000L
    private const val POLL_MS = 500
}
