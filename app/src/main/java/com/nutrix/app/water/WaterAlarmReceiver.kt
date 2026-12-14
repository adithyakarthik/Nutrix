package com.nutrix.app.water

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.nutrix.app.NutrixApplication
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Fires one water reminder and arms the next.
 *
 * This runs off an exact [android.app.AlarmManager] alarm rather than a WorkManager job — see
 * [WaterReminderScheduler] for why that distinction is what makes the schedule actually regular.
 * It stays quiet when the goal is already met: an app that nags you after you have done the
 * thing gets its notifications turned off, and then it cannot help at all.
 */
class WaterAlarmReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val container = (context.applicationContext as? NutrixApplication)?.container ?: return
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val settings = container.waterRepository.currentSettings()
                if (!settings.remindersEnabled) return@launch

                val now = LocalDateTime.now()
                val insideWindow = now.toLocalTime() >= LocalTime.ofSecondOfDay(settings.activeStartMinute.toLong() * 60) &&
                    now.toLocalTime() <= LocalTime.ofSecondOfDay(settings.activeEndMinute.coerceAtMost(1439).toLong() * 60)

                if (insideWindow) {
                    val consumed = container.waterRepository.dayTotal(LocalDate.now())
                    if (consumed < settings.dailyGoalMl) {
                        WaterNotifications.showReminder(
                            context = context.applicationContext,
                            amountMl = settings.amountPerReminderMl,
                            consumedMl = consumed,
                            goalMl = settings.dailyGoalMl,
                        )
                    }
                }

                WaterReminderScheduler.reschedule(context.applicationContext, settings, now)
            } finally {
                pending.finish()
            }
        }
    }
}
