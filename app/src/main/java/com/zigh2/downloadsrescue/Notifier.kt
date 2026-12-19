package com.zigh2.downloadsrescue

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent

object Notifier {
    private const val CHANNEL = "progress"

    fun show(ctx: Context, text: String) {
        try {
            val nm = ctx.getSystemService(NotificationManager::class.java) ?: return
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL, "التقدم", NotificationManager.IMPORTANCE_LOW)
            )
            val pi = PendingIntent.getActivity(
                ctx, 0, Intent(ctx, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
            )
            val n = Notification.Builder(ctx, CHANNEL)
                .setSmallIcon(android.R.drawable.stat_sys_download)
                .setContentTitle("استعادة التنزيلات")
                .setContentText(text)
                .setContentIntent(pi)
                .setOnlyAlertOnce(true)
                .build()
            nm.notify(1, n)
        } catch (e: Exception) {
            // الإشعار اختياري
        }
    }
}
