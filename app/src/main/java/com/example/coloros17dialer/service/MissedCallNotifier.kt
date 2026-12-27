package com.example.coloros17dialer.service

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.coloros17dialer.R
import com.example.coloros17dialer.core.data.TelecomRepository
import com.example.coloros17dialer.core.spam.VietnamesePhoneClassifier
import com.example.coloros17dialer.ui.MainDialerActivity
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Missed-call notifications for ColorOS17Dialer.
 *
 * Posted from LiquidInCallService when an incoming call disconnects
 * unanswered with DisconnectCause.MISSED (user-rejected calls are
 * intentionally not notified). Tapping the notification opens the
 * missed-calls filter; actions call back or send an SMS.
 */
object MissedCallNotifier {

    private const val CHANNEL_ID = "coloros17_missed_calls"
    private const val GROUP_KEY = "coloros17_missed_calls_group"
    private const val SUMMARY_ID = 7100
    private const val DUPLICATE_WINDOW_MS = 20_000L

    private var lastNumberKey = ""
    private var lastNotifiedAtMs = 0L

    private fun canPost(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED

    /**
     * Cả dịch vụ cuộc gọi lẫn hệ thống đều có thể báo cùng một cuộc gọi nhỡ.
     * Trả về true nếu cuộc này vừa được báo xong.
     */
    @Synchronized
    private fun isDuplicate(rawNumber: String): Boolean {
        val key = VietnamesePhoneClassifier.normalizeNumber(rawNumber).ifEmpty { rawNumber.trim() }
        val now = System.currentTimeMillis()
        if (key == lastNumberKey && now - lastNotifiedAtMs < DUPLICATE_WINDOW_MS) return true
        lastNumberKey = key
        lastNotifiedAtMs = now
        return false
    }

    @Synchronized
    private fun notifiedJustNow(): Boolean =
        System.currentTimeMillis() - lastNotifiedAtMs < DUPLICATE_WINDOW_MS

    /** Có nhiều cuộc nhỡ nhưng hệ thống không cho biết số (thường là sau khi khởi động lại máy). */
    fun notifySummaryOnly(context: Context, count: Int) {
        if (!canPost(context) || notifiedJustNow()) return
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        ensureChannel(nm)
        try {
            nm.notify(
                SUMMARY_ID,
                NotificationCompat.Builder(context, CHANNEL_ID)
                    .setSmallIcon(R.drawable.ic_phone_filled)
                    .setContentTitle("$count cuộc gọi nhỡ")
                    .setContentText("Chạm để xem các cuộc gọi nhỡ")
                    .setCategory(NotificationCompat.CATEGORY_MISSED_CALL)
                    .setAutoCancel(true)
                    .setOnlyAlertOnce(true)
                    .setContentIntent(openMissedIntent(context, SUMMARY_ID))
                    .build()
            )
        } catch (_: Throwable) {
        }
    }

    private fun openMissedIntent(context: Context, requestCode: Int): PendingIntent = PendingIntent.getActivity(
        context,
        requestCode,
        Intent(context, MainDialerActivity::class.java).apply {
            action = MainDialerActivity.ACTION_OPEN_MISSED
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        },
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    fun notifyMissedCall(context: Context, rawNumber: String) {
        if (rawNumber.isBlank() || !canPost(context) || isDuplicate(rawNumber)) return

        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE)
            as? NotificationManager ?: return
        ensureChannel(nm)

        val contactName = try {
            TelecomRepository(context).findContactNameByNumber(rawNumber)
        } catch (_: Throwable) {
            null
        }
        val displayName = contactName?.takeIf { it.isNotBlank() } ?: rawNumber
        val timeText = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())
        val notifId = 7200 + (rawNumber.hashCode() and 0x3FF)

        val openMissedPi = openMissedIntent(context, notifId)

        // Gọi lại ngay bằng SIM đã nhớ cho số này, không phải bấm thêm lần nữa.
        val callBackPi = PendingIntent.getBroadcast(
            context,
            notifId + 10000,
            Intent(context, CallActionReceiver::class.java)
                .setAction(CallActionReceiver.ACTION_CALL_BACK)
                .putExtra(CallActionReceiver.EXTRA_NUMBER, rawNumber),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val smsIntent = Intent(Intent.ACTION_SENDTO).apply {
            data = Uri.fromParts("smsto", rawNumber, null)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val smsPi = PendingIntent.getActivity(
            context,
            notifId + 20000,
            smsIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val body = if (displayName == rawNumber) {
            "$rawNumber · $timeText"
        } else {
            "$displayName · $rawNumber · $timeText"
        }

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_phone_filled)
            .setContentTitle("Cuộc gọi nhỡ")
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_MISSED_CALL)
            .setAutoCancel(true)
            .setGroup(GROUP_KEY)
            .setContentIntent(openMissedPi)
            .addAction(R.drawable.ic_phone_filled, "Gọi lại", callBackPi)
            .addAction(R.drawable.ic_sms_quick, "Nhắn tin", smsPi)
            .build()

        try {
            nm.notify(notifId, notification)
        } catch (_: Throwable) {
            return
        }

        // Group summary so multiple missed calls collapse into one entry.
        val summary = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_phone_filled)
            .setContentTitle("Cuộc gọi nhỡ")
            .setContentText("Chạm để xem các cuộc gọi nhỡ")
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_MISSED_CALL)
            .setAutoCancel(true)
            .setGroup(GROUP_KEY)
            .setGroupSummary(true)
            .setContentIntent(openMissedPi)
            .build()
        nm.notify(SUMMARY_ID, summary)
    }

    /** Call when the user opens the missed-calls list. */
    fun clearAll(context: Context) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE)
            as? NotificationManager ?: return
        try {
            nm.activeNotifications
                .filter { it.notification.group == GROUP_KEY }
                .forEach { nm.cancel(it.id) }
            nm.cancel(SUMMARY_ID)
        } catch (_: Throwable) {
        }
    }

    private fun ensureChannel(nm: NotificationManager) {
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Cuộc gọi nhỡ",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Thông báo khi có cuộc gọi đến bị nhỡ"
            enableVibration(true)
        }
        nm.createNotificationChannel(channel)
    }
}
