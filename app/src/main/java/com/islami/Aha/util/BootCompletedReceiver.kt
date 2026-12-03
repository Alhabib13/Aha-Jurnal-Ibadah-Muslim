package com.islami.Aha.util

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.islami.Aha.data.local.HabitDao
import com.islami.Aha.data.repository.UserHabitRepository
import com.google.firebase.crashlytics.FirebaseCrashlytics
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class BootCompletedReceiver : BroadcastReceiver() {
    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface BootEntryPoint {
        fun userHabitRepository(): UserHabitRepository
        fun habitDao(): HabitDao
    }

    companion object {
        private const val ACTION_QUICKBOOT = "android.intent.action.QUICKBOOT_POWERON"
        /** AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED (API 31). */
        private const val ACTION_EXACT_ALARM_PERMISSION_CHANGED =
            "android.app.action.SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED"
    }

    override fun onReceive(context: Context, intent: Intent) {
        val izinAlarmBerubah = intent.action == ACTION_EXACT_ALARM_PERMISSION_CHANGED
        if (intent.action != Intent.ACTION_BOOT_COMPLETED && intent.action != ACTION_QUICKBOOT && !izinAlarmBerubah) return
        // Izin "Alarm & pengingat" baru diberikan: alarm lama masih longgar, jadwalkan ulang.
        if (izinAlarmBerubah && !NotificationScheduler.canScheduleExactAlarms(context)) return

        Log.d("BootCompletedReceiver", "Restoring alarms (${intent.action})")
        NotificationScheduler.createNotificationChannel(context)

        val pendingResult = goAsync()

        CoroutineScope(Dispatchers.IO).launch {
            try {
                runCatching {
                    val entryPoint = EntryPointAccessors.fromApplication(
                        context.applicationContext,
                        BootEntryPoint::class.java
                    )
                    val userRepository = entryPoint.userHabitRepository()
                    val habitDao = entryPoint.habitDao()

                    val isHaidh = com.islami.Aha.util.UserPreferencesManager.isHaidhMode.value
                    
                    userRepository.getActiveReminderHabits().forEach { habit ->
                        if (!com.islami.Aha.data.research.ModeCutiPolicy.pengingatAktif(habit.name, isHaidh)) {
                            return@forEach // Skip schedule
                        }
                        val parts = habit.reminderTime?.split(":") ?: return@forEach
                        if (parts.size == 2) {
                            val hour = parts[0].toIntOrNull() ?: return@forEach
                            val minute = parts[1].toIntOrNull() ?: return@forEach
                            NotificationScheduler.scheduleHabitReminder(
                                context = context,
                                habitId = habit.id,
                                habitName = habit.name,
                                hour = hour,
                                minute = minute
                            )
                        }
                    }

                    habitDao.getActiveReminderHabits().forEach { habit ->
                        if (!com.islami.Aha.data.research.ModeCutiPolicy.pengingatAktif(habit.name, isHaidh)) {
                            return@forEach // Skip schedule
                        }
                        val parts = habit.time.split(":")
                        if (parts.size == 2) {
                            val hour = parts[0].toIntOrNull() ?: return@forEach
                            val minute = parts[1].toIntOrNull() ?: return@forEach
                            NotificationScheduler.scheduleHabitReminder(
                                context = context,
                                habitId = "default_${habit.id}",
                                habitName = habit.name,
                                hour = hour,
                                minute = minute
                            )
                        }
                    }
                    // 1.3.0: pertanyaan "Sudah sholat?" / pengingat terakhir yang belum berbunyi.
                    PengingatSholat.pulihkan(context)
                }.onFailure { e ->
                    Log.e("BootCompletedReceiver", "Failed to restore alarms", e)
                    com.islami.Aha.util.logCrashlyticsSafe(e)
                }
                com.islami.Aha.ui.widget.AhaWidgetUpdater.requestUpdate(context)
            } finally {
                pendingResult.finish()
            }
        }
    }
}
