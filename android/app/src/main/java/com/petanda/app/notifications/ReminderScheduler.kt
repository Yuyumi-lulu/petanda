package com.petanda.app.notifications

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import com.petanda.app.data.LocalStore
import com.petanda.app.data.MYT_ZONE
import com.petanda.app.data.ScheduleSlot
import com.petanda.app.data.minToTime12
import java.time.ZonedDateTime
import java.time.temporal.WeekFields
import java.util.Locale

object ReminderScheduler {
    const val CHANNEL_ID = "petanda_class_reminders"
    const val EXTRA_TITLE = "extra_title"
    const val EXTRA_TEXT = "extra_text"
    private const val REQUEST_CODE = 4201

    fun ensureChannel(context: Context) {
        val mgr = context.getSystemService(NotificationManager::class.java) ?: return
        val existing = mgr.getNotificationChannel(CHANNEL_ID)
        if (existing == null) {
            val ch = NotificationChannel(
                CHANNEL_ID,
                "Class Reminders",
                NotificationManager.IMPORTANCE_HIGH,
            ).apply {
                description = "Upcoming class alerts before sessions start"
            }
            mgr.createNotificationChannel(ch)
        }
    }

    fun cancel(context: Context) {
        val am = context.getSystemService(AlarmManager::class.java) ?: return
        val pi = PendingIntent.getBroadcast(
            context,
            REQUEST_CODE,
            Intent(context, ReminderReceiver::class.java),
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE,
        )
        if (pi != null) {
            am.cancel(pi)
            pi.cancel()
        }
    }

    fun scheduleNext(context: Context) {
        ensureChannel(context)
        val store = LocalStore(context)
        val settings = store.loadSettings()
        if (!settings.remindersEnabled || settings.reminderLeadMinutes <= 0) {
            cancel(context)
            return
        }
        val slots = store.loadSlots()
        val now = ZonedDateTime.now(MYT_ZONE)
        val lead = settings.reminderLeadMinutes.toLong()

        var bestTrigger: ZonedDateTime? = null
        var bestSlot: ScheduleSlot? = null

        for (offset in 0L..14L) {
            val candidateDate = now.toLocalDate().plusDays(offset)
            val candDow = candidateDate.dayOfWeek.value % 7
            val dateStr = String.format(Locale.US, "%04d-%02d-%02d", candidateDate.year, candidateDate.monthValue, candidateDate.dayOfMonth)
            val weekNum = candidateDate.get(WeekFields.ISO.weekOfWeekBasedYear())
            val parity = if (weekNum % 2 == 1) "odd" else "even"

            for (s in slots) {
                if (s.day != candDow || s.startMin >= s.endMin) continue
                if (s.weekParity != "all" && s.weekParity != parity) continue
                if (s.startDate.isNotEmpty() && dateStr < s.startDate) continue
                if (s.endDate.isNotEmpty() && dateStr > s.endDate) continue

                val classStart = candidateDate.atStartOfDay(MYT_ZONE).plusMinutes(s.startMin.toLong())
                val triggerAt = classStart.minusMinutes(lead)
                if (triggerAt.isAfter(now.plusSeconds(15))) {
                    if (bestTrigger == null || triggerAt.isBefore(bestTrigger)) {
                        bestTrigger = triggerAt
                        bestSlot = s
                    }
                }
            }
        }

        val slot = bestSlot ?: run { cancel(context); return }
        val triggerMs = bestTrigger!!.toInstant().toEpochMilli()
        val title = "In ${settings.reminderLeadMinutes} min: ${slot.courseCode.ifEmpty { "Class" }}"
        val body = buildString {
            if (slot.title.isNotEmpty()) append(slot.title).append(" · ")
            append(minToTime12(slot.startMin))
            if (slot.venue.isNotEmpty()) append(" · ").append(slot.venue)
        }

        val intent = Intent(context, ReminderReceiver::class.java).apply {
            putExtra(EXTRA_TITLE, title)
            putExtra(EXTRA_TEXT, body)
        }
        val pi = PendingIntent.getBroadcast(
            context,
            REQUEST_CODE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val am = context.getSystemService(AlarmManager::class.java) ?: return
        am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerMs, pi)
    }
}
