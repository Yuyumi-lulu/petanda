package com.petanda.app.widget

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import com.petanda.app.data.LocalStore
import com.petanda.app.data.MYT_ZONE
import com.petanda.app.data.ScheduleSlot
import java.time.ZonedDateTime
import java.time.temporal.WeekFields
import java.util.Locale

object WidgetRefreshScheduler {
    const val ACTION_WIDGET_TICK = "com.petanda.app.ACTION_WIDGET_TICK"
    const val ACTION_WIDGET_REFRESH = "com.petanda.app.ACTION_WIDGET_REFRESH"
    private const val REQUEST_CODE = 4202

    fun computeNextRefreshEpochMs(slots: List<ScheduleSlot>, now: ZonedDateTime): Long {
        val threshold = now.plusSeconds(3)
        val midnightNext = now.toLocalDate().plusDays(1).atStartOfDay(MYT_ZONE).plusSeconds(5)
        var earliestBoundary: ZonedDateTime = midnightNext
        var isLiveNow = false
        var nextWithinTwoHours = false

        val nowDow = now.dayOfWeek.value % 7
        val nowMin = now.hour * 60 + now.minute
        val nowDateStr = String.format(Locale.US, "%04d-%02d-%02d", now.year, now.monthValue, now.dayOfMonth)
        val nowWeek = now.get(WeekFields.ISO.weekOfWeekBasedYear())
        val nowParity = if (nowWeek % 2 == 1) "odd" else "even"

        for (offset in 0L..14L) {
            val candidateDate = now.toLocalDate().plusDays(offset)
            val candDow = candidateDate.dayOfWeek.value % 7
            val dateStr = String.format(Locale.US, "%04d-%02d-%02d", candidateDate.year, candidateDate.monthValue, candidateDate.dayOfMonth)
            val weekNum = candidateDate.get(WeekFields.ISO.weekOfWeekBasedYear())
            val parity = if (weekNum % 2 == 1) "odd" else "even"

            for (s in slots) {
                if (s.day != candDow || s.startMin >= s.endMin || s.endMin > 1440) continue
                if (s.weekParity.isNotEmpty() && s.weekParity != "all" && s.weekParity != parity) continue
                if (s.startDate.isNotEmpty() && dateStr < s.startDate) continue
                if (s.endDate.isNotEmpty() && dateStr > s.endDate) continue

                if (offset == 0L && candDow == nowDow && dateStr == nowDateStr && (s.weekParity.isEmpty() || s.weekParity == "all" || s.weekParity == nowParity)) {
                    if (s.startMin <= nowMin && nowMin < s.endMin) {
                        isLiveNow = true
                    }
                    if (s.startMin > nowMin && (s.startMin - nowMin) <= 120) {
                        nextWithinTwoHours = true
                    }
                }

                val startAt = candidateDate.atStartOfDay(MYT_ZONE).plusMinutes(s.startMin.toLong())
                val endAt = candidateDate.atStartOfDay(MYT_ZONE).plusMinutes(s.endMin.toLong())
                if (startAt.isAfter(threshold) && startAt.isBefore(earliestBoundary)) {
                    earliestBoundary = startAt
                }
                if (endAt.isAfter(threshold) && endAt.isBefore(earliestBoundary)) {
                    earliestBoundary = endAt
                }
            }
        }

        val freshnessCap = when {
            isLiveNow -> now.plusMinutes(5)
            nextWithinTwoHours -> now.plusMinutes(10)
            else -> now.plusMinutes(30)
        }

        val target = if (earliestBoundary.isBefore(freshnessCap)) earliestBoundary else freshnessCap
        return target.toInstant().toEpochMilli()
    }

    fun scheduleNext(context: Context) {
        val mgr = AppWidgetManager.getInstance(context)
        val ids = mgr.getAppWidgetIds(ComponentName(context, PetandaWidgetProvider::class.java))
        if (ids.isEmpty()) {
            cancel(context)
            return
        }

        val slots = LocalStore(context).loadSlots()
        val triggerMs = computeNextRefreshEpochMs(slots, ZonedDateTime.now(MYT_ZONE))
        val am = context.getSystemService(AlarmManager::class.java) ?: return
        val intent = Intent(context, PetandaWidgetProvider::class.java).apply {
            action = ACTION_WIDGET_TICK
        }
        val pi = PendingIntent.getBroadcast(
            context,
            REQUEST_CODE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        runCatching {
            val canExact = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || am.canScheduleExactAlarms()
            if (canExact) {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerMs, pi)
            } else {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerMs, pi)
            }
        }.onFailure {
            runCatching { am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerMs, pi) }
        }
    }

    fun cancel(context: Context) {
        val am = context.getSystemService(AlarmManager::class.java) ?: return
        val pi = PendingIntent.getBroadcast(
            context,
            REQUEST_CODE,
            Intent(context, PetandaWidgetProvider::class.java).setAction(ACTION_WIDGET_TICK),
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE,
        )
        if (pi != null) {
            am.cancel(pi)
            pi.cancel()
        }
    }
}
