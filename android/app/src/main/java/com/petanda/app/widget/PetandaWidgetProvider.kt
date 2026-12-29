package com.petanda.app.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.petanda.app.MainActivity
import com.petanda.app.R
import com.petanda.app.data.LocalStore
import com.petanda.app.data.ScheduleSlot
import com.petanda.app.data.getMalaysiaNow
import com.petanda.app.data.minToTime12
import com.petanda.app.rust.PetandaNative

class PetandaWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray,
    ) {
        for (id in appWidgetIds) {
            updateWidget(context, appWidgetManager, id)
        }
    }

    companion object {
        fun updateAll(context: Context) {
            val mgr = AppWidgetManager.getInstance(context)
            val ids = mgr.getAppWidgetIds(ComponentName(context, PetandaWidgetProvider::class.java))
            for (id in ids) {
                updateWidget(context, mgr, id)
            }
        }

        private fun updateWidget(context: Context, mgr: AppWidgetManager, widgetId: Int) {
            val views = RemoteViews(context.packageName, R.layout.widget_petanda)
            val store = LocalStore(context)
            val slots = store.loadSlots()
            val now = getMalaysiaNow()

            views.setTextViewText(R.id.widget_clock, "${now.timeLabel} MYT")

            val result = PetandaNative.findNowAndNextSync(
                slotsJson = ScheduleSlot.listToJson(slots),
                day = now.day,
                minuteOfDay = now.minuteOfDay,
                parity = now.parity,
                dateStr = now.dateStr,
            ).getOrNull()

            val currentObj = result?.optJSONObject("current")
            val nextObj = result?.optJSONObject("next")
            val nextLabel = result?.optString("nextDayLabel", "Upcoming") ?: "Upcoming"

            when {
                currentObj != null -> {
                    val s = ScheduleSlot.fromJson(currentObj)
                    views.setTextViewText(R.id.widget_badge, "● NOW")
                    views.setTextViewText(
                        R.id.widget_title,
                        "${s.courseCode.ifEmpty { "EVENT" }}${if (s.title.isNotEmpty()) " — ${s.title}" else ""}",
                    )
                    views.setTextViewText(
                        R.id.widget_meta,
                        "${minToTime12(s.startMin)}–${minToTime12(s.endMin)}${if (s.venue.isNotEmpty()) " · ${s.venue}" else ""}",
                    )
                }
                nextObj != null -> {
                    val s = ScheduleSlot.fromJson(nextObj)
                    views.setTextViewText(R.id.widget_badge, "NEXT · ${nextLabel.uppercase()}")
                    views.setTextViewText(
                        R.id.widget_title,
                        "${s.courseCode.ifEmpty { "EVENT" }}${if (s.title.isNotEmpty()) " — ${s.title}" else ""}",
                    )
                    views.setTextViewText(
                        R.id.widget_meta,
                        "${minToTime12(s.startMin)}–${minToTime12(s.endMin)}${if (s.venue.isNotEmpty()) " · ${s.venue}" else ""}",
                    )
                }
                else -> {
                    views.setTextViewText(R.id.widget_badge, "PETANDA")
                    views.setTextViewText(R.id.widget_title, "No upcoming classes")
                    views.setTextViewText(R.id.widget_meta, "Tap to add or import UiTM classes")
                }
            }

            val launchIntent = Intent(context, MainActivity::class.java)
            val pi = PendingIntent.getActivity(
                context,
                0,
                launchIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            views.setOnClickPendingIntent(R.id.widget_root, pi)
            mgr.updateAppWidget(widgetId, views)
        }
    }
}
