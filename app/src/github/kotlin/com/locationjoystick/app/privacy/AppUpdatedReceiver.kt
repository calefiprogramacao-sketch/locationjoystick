package com.locationjoystick.app.privacy

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.locationjoystick.app.MainActivity
import com.locationjoystick.app.R
import com.locationjoystick.core.common.constants.AppConstants.NotificationConstants
import com.locationjoystick.core.common.util.LocaleContextWrapper
import com.locationjoystick.core.common.util.installedVersionName
import com.locationjoystick.core.common.util.shortVersionLabel

/** Says that an update finished: installing it kills the app, so nothing else on screen would. */
class AppUpdatedReceiver : BroadcastReceiver() {
    override fun onReceive(
        context: Context,
        intent: Intent,
    ) {
        if (intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        val manager = NotificationManagerCompat.from(context)
        if (!manager.areNotificationsEnabled()) return
        val localized = LocaleContextWrapper.wrap(context)
        manager.createNotificationChannel(
            NotificationChannel(
                NotificationConstants.CHANNEL_ID_APP_UPDATED,
                localized.getString(R.string.app_updated_channel_name),
                NotificationManager.IMPORTANCE_DEFAULT,
            ),
        )
        val openApp =
            PendingIntent.getActivity(
                context,
                NotificationConstants.ID_APP_UPDATED,
                Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_IMMUTABLE,
            )
        val notification =
            NotificationCompat
                .Builder(context, NotificationConstants.CHANNEL_ID_APP_UPDATED)
                .setSmallIcon(android.R.drawable.stat_sys_download_done)
                .setContentTitle(
                    localized.getString(R.string.app_updated_notification_title, shortVersionLabel(installedVersionName(context))),
                ).setContentText(localized.getString(R.string.app_updated_notification_text))
                .setContentIntent(openApp)
                .setAutoCancel(true)
                .build()
        // areNotificationsEnabled() above covers the POST_NOTIFICATIONS check lint cannot trace.
        @Suppress("MissingPermission")
        manager.notify(NotificationConstants.ID_APP_UPDATED, notification)
    }
}
