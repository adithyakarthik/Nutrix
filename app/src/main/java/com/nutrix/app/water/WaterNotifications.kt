package com.nutrix.app.water

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.nutrix.app.MainActivity
import com.nutrix.app.R

object WaterNotifications {

    const val CHANNEL_ID = "water_reminders"
    const val NOTIFICATION_ID = 4201
    const val TEST_NOTIFICATION_ID = 4203

    /**
     * A short double-pulse. Most smartwatch companion apps — Noise's included — mirror a
     * notification's own vibration onto the watch rather than inventing their own pattern, so
     * this is also effectively "the buzz pattern you feel on your wrist".
     */
    private val VIBRATION_PATTERN = longArrayOf(0, 220, 120, 220)

    fun createChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            context.getString(R.string.water_channel_name),
            // HIGH rather than DEFAULT: several watch-companion apps (Noise's Health app
            // included) only mirror notifications they consider important, and HIGH is also
            // what makes Android show a heads-up banner instead of silently filing it away.
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            description = context.getString(R.string.water_channel_description)
            setShowBadge(true)
            enableVibration(true)
            vibrationPattern = VIBRATION_PATTERN
        }
        context.getSystemService(NotificationManager::class.java)?.createNotificationChannel(channel)
    }

    fun hasPermission(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED

    /**
     * Posts the nudge. The amount is in the title because the whole point of the setting is
     * that the user decided how much a drink is — a generic "time to hydrate" wastes it.
     */
    fun showReminder(context: Context, amountMl: Int, consumedMl: Int, goalMl: Int) {
        if (!hasPermission(context)) return

        val openApp = PendingIntent.getActivity(
            context,
            0,
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra(MainActivity.EXTRA_DESTINATION, MainActivity.DESTINATION_WATER)
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val logIntent = PendingIntent.getBroadcast(
            context,
            1,
            Intent(context, WaterActionReceiver::class.java).apply {
                action = WaterActionReceiver.ACTION_LOG
                putExtra(WaterActionReceiver.EXTRA_AMOUNT_ML, amountMl)
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val snoozeIntent = PendingIntent.getBroadcast(
            context,
            2,
            Intent(context, WaterActionReceiver::class.java).apply {
                action = WaterActionReceiver.ACTION_SNOOZE
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        val remaining = (goalMl - consumedMl).coerceAtLeast(0)
        val body = if (remaining == 0) {
            "You have hit your ${formatLitres(goalMl)} goal today. Keep sipping if you are still thirsty."
        } else {
            "${formatLitres(consumedMl)} of ${formatLitres(goalMl)} so far — ${formatLitres(remaining)} to go."
        }

        val notification = baseBuilder(context)
            .setContentTitle("Time for $amountMl ml of water")
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setContentIntent(openApp)
            .setProgress(goalMl.coerceAtLeast(1), consumedMl.coerceAtMost(goalMl), false)
            .addAction(R.drawable.ic_water_notification, "Drank $amountMl ml", logIntent)
            .addAction(R.drawable.ic_water_notification, "Snooze 15 min", snoozeIntent)
            .build()

        runCatching { NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notification) }
    }

    /**
     * Fires one notification immediately, independent of the reminder schedule, so the user can
     * check whether their watch buzzes without waiting for the next real reminder.
     */
    fun showTestReminder(context: Context): Boolean {
        if (!hasPermission(context)) return false
        val notification = baseBuilder(context)
            .setContentTitle("Nutrix test buzz 💧")
            .setContentText("If your watch didn't just vibrate, check notification mirroring is on for Nutrix in your Noise app.")
            .setStyle(
                NotificationCompat.BigTextStyle().bigText(
                    "This is a manual test, not a real reminder — it doesn't count against your water log. " +
                        "If your watch didn't just vibrate, open your watch's companion app, find its " +
                        "notification settings, and make sure Nutrix (or \"all apps\") is enabled there.",
                ),
            )
            .build()
        return runCatching { NotificationManagerCompat.from(context).notify(TEST_NOTIFICATION_ID, notification) }
            .isSuccess
    }

    fun cancel(context: Context) {
        NotificationManagerCompat.from(context).cancel(NOTIFICATION_ID)
    }

    private fun baseBuilder(context: Context): NotificationCompat.Builder =
        NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_water_notification)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setVibrate(VIBRATION_PATTERN)
            .setAutoCancel(true)

    private fun formatLitres(ml: Int): String =
        if (ml < 1000) "$ml ml" else String.format("%.1f L", ml / 1000.0)
}
