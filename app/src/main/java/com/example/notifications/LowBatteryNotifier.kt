package com.example.notifications

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.example.MainActivity
import com.example.R
import com.example.bluetooth.BluetoothPermissionsHelper
import com.example.data.VoltLinkSettings

object LowBatteryNotifier {
    const val CHANNEL_LOW_BATTERY = "voltlink_low_battery_alerts"
    const val CHANNEL_LIVE_MONITOR = "voltlink_live_monitor"
    const val MONITOR_NOTIFICATION_ID = 1001
    private const val TEST_NOTIFICATION_ID = 9001

    fun ensureChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return

        val lowChannel = NotificationChannel(
            CHANNEL_LOW_BATTERY,
            context.getString(R.string.notif_channel_low_battery_name),
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            description = context.getString(R.string.notif_channel_low_battery_desc)
            enableVibration(true)
            val soundUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
            setSound(
                soundUri,
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_NOTIFICATION)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build(),
            )
        }

        val monitorChannel = NotificationChannel(
            CHANNEL_LIVE_MONITOR,
            context.getString(R.string.notif_channel_monitor_name),
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = context.getString(R.string.notif_channel_monitor_desc)
            setShowBadge(false)
            enableVibration(false)
            setSound(null, null)
        }

        manager.createNotificationChannels(listOf(lowChannel, monitorChannel))
    }

    fun sendLowBatteryNotification(
        context: Context,
        deviceAddress: String,
        deviceName: String,
        batteryLevel: Int,
        threshold: Int,
        settings: VoltLinkSettings,
    ): Boolean {
        if (!BluetoothPermissionsHelper.hasNotificationPermission(context)) return false
        ensureChannels(context)

        val openAppIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(MainActivity.EXTRA_DEVICE_ADDRESS, deviceAddress)
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            deviceAddress.hashCode(),
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val title = context.getString(R.string.notif_low_title, deviceName)
        val body = context.getString(R.string.notif_low_body, deviceName, batteryLevel, threshold)

        val builder = NotificationCompat.Builder(context, CHANNEL_LOW_BATTERY)
            .setSmallIcon(R.drawable.ic_stat_battery_alert)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setColor(context.getColor(R.color.volt_coral))
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)

        if (!settings.soundEnabled) {
            builder.setSilent(true)
        } else {
            builder.setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION))
        }

        if (settings.vibrationEnabled && settings.soundEnabled) {
            builder.setVibrate(longArrayOf(0L, 250L, 120L, 250L))
        } else if (!settings.vibrationEnabled) {
            builder.setVibrate(null)
        }

        return try {
            NotificationManagerCompat.from(context).notify(
                deviceAddress.hashCode(),
                builder.build(),
            )
            true
        } catch (_: SecurityException) {
            false
        }
    }

    fun sendTestNotification(context: Context, threshold: Int, settings: VoltLinkSettings): Boolean {
        if (!BluetoothPermissionsHelper.hasNotificationPermission(context)) return false
        ensureChannels(context)

        val openAppIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            TEST_NOTIFICATION_ID,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val title = context.getString(R.string.notif_low_title, "Test Accessory")
        val body = context.getString(
            R.string.notif_low_body,
            "Test Accessory",
            (threshold - 5).coerceAtLeast(1),
            threshold,
        )

        val builder = NotificationCompat.Builder(context, CHANNEL_LOW_BATTERY)
            .setSmallIcon(R.drawable.ic_stat_battery_alert)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setColor(context.getColor(R.color.volt_coral))
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)

        if (!settings.soundEnabled) {
            builder.setSilent(true)
        }

        return try {
            NotificationManagerCompat.from(context).notify(TEST_NOTIFICATION_ID, builder.build())
            true
        } catch (_: SecurityException) {
            false
        }
    }

    fun buildMonitorNotification(
        context: Context,
        connectedCount: Int,
        lowestLevel: Int?,
    ): Notification {
        ensureChannels(context)
        val openAppIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            MONITOR_NOTIFICATION_ID,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val body = if (connectedCount <= 0) {
            context.getString(R.string.notif_monitor_body_empty)
        } else {
            val lowestText = lowestLevel?.let { "$it%" } ?: context.getString(R.string.battery_unknown)
            context.getString(R.string.notif_monitor_body_count, connectedCount, lowestText)
        }

        return NotificationCompat.Builder(context, CHANNEL_LIVE_MONITOR)
            .setSmallIcon(R.drawable.ic_stat_voltlink)
            .setContentTitle(context.getString(R.string.notif_monitor_title))
            .setContentText(body)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setColor(context.getColor(R.color.volt_cyan))
            .setContentIntent(pendingIntent)
            .build()
    }
}
