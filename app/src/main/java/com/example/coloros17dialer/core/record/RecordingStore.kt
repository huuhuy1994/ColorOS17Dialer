package com.example.coloros17dialer.core.record

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.MediaStore
import androidx.core.content.FileProvider
import com.example.coloros17dialer.core.spam.VietnamesePhoneClassifier
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class CallRecording(
    val file: File,
    val startedAtMs: Long,
    val incoming: Boolean,
    val twoWay: Boolean,
    val durationMs: Long,
    val number: String
)

/**
 * Mọi thông tin của bản ghi nằm ngay trong tên tệp nên không cần cơ sở dữ liệu riêng:
 * `rec_<thời điểm>_<i|o>_<t|m>_<thời lượng ms>_<số>.m4a`.
 */
object RecordingNames {
    const val EXTENSION = ".m4a"
    private val PATTERN = Regex("""rec_(\d{1,15})_([io])_([tm])_(\d{1,12})_([0-9psh]*)\.m4a""")

    fun build(startedAtMs: Long, incoming: Boolean, twoWay: Boolean, durationMs: Long, number: String): String {
        val n = number.mapNotNull {
            when (it) {
                in '0'..'9' -> it
                '+' -> 'p'
                '*' -> 's'
                '#' -> 'h'
                else -> null
            }
        }.joinToString("")
        val dir = if (incoming) "i" else "o"
        val engine = if (twoWay) "t" else "m"
        return "rec_${startedAtMs}_${dir}_${engine}_${durationMs}_$n$EXTENSION"
    }

    fun parse(file: File): CallRecording? {
        val m = PATTERN.matchEntire(file.name) ?: return null
        val (at, dir, engine, dur, num) = m.destructured
        return CallRecording(
            file = file,
            startedAtMs = at.toLongOrNull() ?: return null,
            incoming = dir == "i",
            twoWay = engine == "t",
            durationMs = dur.toLongOrNull() ?: return null,
            number = num.replace('p', '+').replace('s', '*').replace('h', '#')
        )
    }
}

object RecordingStore {
    private const val DIR = "recordings"
    private const val PART_SUFFIX = ".part"

    fun directory(context: Context): File = File(context.filesDir, DIR).apply { mkdirs() }

    fun newPartFile(context: Context, startedAtMs: Long): File =
        File(directory(context), "tmp_$startedAtMs$PART_SUFFIX")

    /** Đổi tệp tạm thành bản ghi hoàn chỉnh. Trả về null nếu không đổi tên được. */
    fun commit(
        part: File,
        startedAtMs: Long,
        incoming: Boolean,
        twoWay: Boolean,
        durationMs: Long,
        number: String
    ): CallRecording? {
        val target = File(part.parentFile, RecordingNames.build(startedAtMs, incoming, twoWay, durationMs, number))
        return if (part.renameTo(target)) RecordingNames.parse(target) else null
    }

    /** Bản ghi mới nhất đứng trước. */
    fun list(context: Context): List<CallRecording> =
        (directory(context).listFiles() ?: emptyArray())
            .mapNotNull { RecordingNames.parse(it) }
            .sortedByDescending { it.startedAtMs }

    fun hasAnyFor(context: Context, normalizedNumber: String): Boolean =
        normalizedNumber.isNotEmpty() && (directory(context).list() ?: emptyArray()).any { name ->
            val r = RecordingNames.parse(File(name))
            r != null && VietnamesePhoneClassifier.normalizeNumber(r.number) == normalizedNumber
        }

    fun delete(recording: CallRecording): Boolean = recording.file.delete()

    fun totalBytes(list: List<CallRecording>): Long = list.sumOf { it.file.length() }

    /** Xóa tệp tạm còn sót khi máy tắt đột ngột và bản ghi quá hạn giữ. keepDays = 0 nghĩa là giữ mãi. */
    fun cleanUp(context: Context, keepDays: Int, nowMs: Long = System.currentTimeMillis()) {
        try {
            val files = directory(context).listFiles() ?: return
            for (f in files) {
                if (f.name.endsWith(PART_SUFFIX) && nowMs - f.lastModified() > STALE_PART_MS) f.delete()
            }
            if (keepDays <= 0) return
            val limit = nowMs - keepDays * DAY_MS
            for (r in list(context)) if (r.startedAtMs < limit) delete(r)
        } catch (_: Throwable) {
        }
    }

    private fun friendlyFileName(recording: CallRecording, label: String): String {
        val time = SimpleDateFormat("yyyy-MM-dd HH.mm", Locale.US).format(Date(recording.startedAtMs))
        val safe = label.filter { it.isLetterOrDigit() || it == ' ' || it == '+' }.trim().ifEmpty { "Cuoc goi" }
        return "$safe $time${RecordingNames.EXTENSION}"
    }

    /** Chép bản ghi ra thư mục Music của máy để mở bằng trình quản lý tệp hoặc giữ lại khi gỡ app. */
    fun exportToMusic(context: Context, recording: CallRecording, label: String): Boolean {
        val resolver = context.contentResolver
        var uri: Uri? = null
        return try {
            val values = ContentValues().apply {
                put(MediaStore.Audio.Media.DISPLAY_NAME, friendlyFileName(recording, label))
                put(MediaStore.Audio.Media.MIME_TYPE, "audio/mp4")
                put(MediaStore.Audio.Media.RELATIVE_PATH, EXPORT_PATH)
                put(MediaStore.Audio.Media.IS_PENDING, 1)
            }
            val collection = MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            val target = resolver.insert(collection, values) ?: return false
            uri = target
            val out = resolver.openOutputStream(target) ?: error("no stream")
            out.use { o -> recording.file.inputStream().use { it.copyTo(o) } }
            resolver.update(target, ContentValues().apply { put(MediaStore.Audio.Media.IS_PENDING, 0) }, null, null)
            true
        } catch (_: Throwable) {
            try {
                uri?.let { resolver.delete(it, null, null) }
            } catch (_: Throwable) {
            }
            false
        }
    }

    fun share(context: Context, recording: CallRecording): Boolean = try {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", recording.file)
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "audio/mp4"
            putExtra(Intent.EXTRA_STREAM, uri)
            clipData = android.content.ClipData.newRawUri("", uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(send, "Chia sẻ bản ghi âm"))
        true
    } catch (_: Throwable) {
        false
    }

    const val EXPORT_PATH = "Music/Ghi am cuoc goi"
    private const val DAY_MS = 24L * 60L * 60L * 1000L
    private const val STALE_PART_MS = 12L * 60L * 60L * 1000L
}
