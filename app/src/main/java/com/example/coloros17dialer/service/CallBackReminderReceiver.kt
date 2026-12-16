package com.example.coloros17dialer.service

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.coloros17dialer.R
import com.example.coloros17dialer.core.reminder.CallBackReminderScheduler
import com.example.coloros17dialer.ui.MainDialerActivity

class CallBackReminderReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        val rawNumber = intent?.getStringExtra(CallBackReminderScheduler.EXTRA_NUMBER) ?: return
        val displayName = intent.getStringExtra(CallBackReminderScheduler.EXTRA_DISPLAY_NAME) ?: rawNumber
        val reqCode = intent.getIntExtra(CallBackReminderScheduler.EXTRA_REQ_CODE, 4001)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }

        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        val channelId = "coloros17_callback_reminders"
        val channel = NotificationChannel(
            channelId,
            "Nhắc gọi lại thông minh",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Thông báo nhắc gọi lại cho các cuộc gọi nhỡ"
        }
        nm.createNotificationChannel(channel)

        val dialIntent = Intent(context, MainDialerActivity::class.java).apply {
            action = Intent.ACTION_DIAL
            data = Uri.fromParts("tel", rawNumber, null)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }
        val dialPi = PendingIntent.getActivity(
            context,
            reqCode,
            dialIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notif = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.drawable.ic_phone_filled)
            .setContentTitle("Nhắc gọi lại · $displayName")
            .setContentText("Chạm để quay số $rawNumber ngay")
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(dialPi)
            .addAction(R.drawable.ic_phone_filled, "Gọi ngay", dialPi)
            .build()

        nm.notify(reqCode, notif)
    }
}
