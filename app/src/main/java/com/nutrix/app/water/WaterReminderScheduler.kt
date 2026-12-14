package com.nutrix.app.water

import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import com.nutrix.app.model.WaterSettings
import com.nutrix.app.nutrition.WaterCalculator
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * Schedules the next water nudge with an exact alarm.
 *
 * This used to be a self-rescheduling WorkManager job. WorkManager's `setInitialDelay` is not a
 * promise — Android is free to defer it to batch work and respect Doze, and on a single enqueued
 * job that slack can run into tens of minutes. That slack is exactly what read as "irregular":
 * the gap the user set was never the gap that actually elapsed.
 *
 * `AlarmManager.setExactAndAllowWhileIdle` is the API Android documents for precisely this
 * case — a user-visible, time-sensitive reminder, not a background chore. Each alarm reschedules
 * the next one in [WaterAlarmReceiver] when it fires, so the chain shape is unchanged; only the
 * timing mechanism is.
 */
object WaterReminderScheduler {

    private const val REQUEST_CODE = 4202
    const val ACTION_FIRE = "com.nutrix.app.action.WATER_ALARM"

    fun reschedule(context: Context, settings: WaterSettings, from: LocalDateTime = LocalDateTime.now()) {
        val alarmManager = context.getSystemService(AlarmManager::class.java) ?: return
        alarmManager.cancel(pendingIntent(context))

        if (!settings.remindersEnabled || settings.intervalMinutes <= 0 || settings.activeMinutes <= 0) {
            return
        }

        val next = WaterCalculator.nextReminderAt(settings, from)
        val triggerAtMillis = next.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        setAlarm(context, alarmManager, triggerAtMillis)
    }

    /** Queues a single reminder [minutes] from now without disturbing the daily rhythm. */
    fun snooze(context: Context, minutes: Int) {
        val alarmManager = context.getSystemService(AlarmManager::class.java) ?: return
        alarmManager.cancel(pendingIntent(context))
        setAlarm(context, alarmManager, System.currentTimeMillis() + minutes * 60_000L)
    }

    fun cancel(context: Context) {
        val alarmManager = context.getSystemService(AlarmManager::class.java) ?: return
        alarmManager.cancel(pendingIntent(context))
    }

    @SuppressLint("MissingPermission")
    // canScheduleExact() is checked below and the method falls back to the non-exact API when
    // it is false, which is the documented pattern — lint cannot see across that branch.
    private fun setAlarm(context: Context, alarmManager: AlarmManager, triggerAtMillis: Long) {
        val intent = pendingIntent(context)
        if (canScheduleExact(context, alarmManager)) {
            alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, intent)
        } else {
            // No exact-alarm grant: still Doze-aware and far steadier than WorkManager's extra
            // batching layer, just not guaranteed to the minute.
            alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, intent)
        }
    }

    /** Whether Nutrix currently holds the permission exact alarms need on Android 12+. */
    fun canScheduleExact(
        context: Context,
        alarmManager: AlarmManager? = context.getSystemService(AlarmManager::class.java),
    ): Boolean = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarmManager?.canScheduleExactAlarms() == true

    /**
     * Opens the system screen where the user grants "Alarms & reminders". Android can revoke
     * this permission on its own if the app sits unused for a long stretch, so this is called
     * both from first-run setup and from a banner that reappears if that happens.
     */
    fun requestExactAlarmPermission(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
        val intent = Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM).apply {
            data = Uri.parse("package:${context.packageName}")
        }
        runCatching { context.startActivity(intent) }
    }

    fun isIgnoringBatteryOptimizations(context: Context): Boolean {
        val powerManager = context.getSystemService(PowerManager::class.java) ?: return true
        return powerManager.isIgnoringBatteryOptimizations(context.packageName)
    }

    /**
     * Opens the system screen to exempt Nutrix from battery optimization. Exact alarms can still
     * be delayed or dropped by OEM battery managers (Xiaomi, Oppo, Vivo and Samsung are the usual
     * culprits) even once this permission is granted — this is the other half of "reliable".
     */
    @SuppressLint("BatteryLife")
    fun requestIgnoreBatteryOptimizations(context: Context) {
        val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
            data = Uri.parse("package:${context.packageName}")
        }
        runCatching { context.startActivity(intent) }
    }

    private fun pendingIntent(context: Context): PendingIntent {
        val intent = Intent(context, WaterAlarmReceiver::class.java).apply { action = ACTION_FIRE }
        return PendingIntent.getBroadcast(
            context,
            REQUEST_CODE,
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
    }
}
