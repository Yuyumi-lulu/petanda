package com.petanda.app.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Color
import android.view.View
import android.widget.RemoteViews
import com.petanda.app.MainActivity
import com.petanda.app.R
import com.petanda.app.data.LocalStore
import com.petanda.app.data.NowNextResult
import com.petanda.app.data.ScheduleSlot
import com.petanda.app.data.findNowAndNextKotlin
import com.petanda.app.data.formatGapDuration
import com.petanda.app.data.getMalaysiaNow
import com.petanda.app.data.minToTime12
import com.petanda.app.rust.PetandaNative
import com.petanda.app.ui.theme.resolveThemeSpec

class PetandaWidgetProvider : AppWidgetProvider() {
    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        WidgetRefreshScheduler.scheduleNext(context)
    }

    override fun onDisabled(context: Context) {
        WidgetRefreshScheduler.cancel(context)
        super.onDisabled(context)
    }

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray,
    ) {
        for (id in appWidgetIds) {
            updateWidget(context, appWidgetManager, id)
        }
        WidgetRefreshScheduler.scheduleNext(context)
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        when (intent.action) {
            WidgetRefreshScheduler.ACTION_WIDGET_TICK,
            WidgetRefreshScheduler.ACTION_WIDGET_REFRESH,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
            Intent.ACTION_DATE_CHANGED,
            -> updateAll(context)
        }
    }

    companion object {
        fun updateAll(context: Context) {
            val mgr = AppWidgetManager.getInstance(context)
            val ids = mgr.getAppWidgetIds(ComponentName(context, PetandaWidgetProvider::class.java))
            if (ids.isEmpty()) {
                WidgetRefreshScheduler.cancel(context)
                return
            }
            for (id in ids) {
                updateWidget(context, mgr, id)
            }
            WidgetRefreshScheduler.scheduleNext(context)
        }

        private fun widgetBgForTheme(themeId: String): Int = when (themeId) {
            "oled" -> R.drawable.widget_bg_oled
            "cyber" -> R.drawable.widget_bg_cyber
            "emerald_oled" -> R.drawable.widget_bg_emerald
            "sunset" -> R.drawable.widget_bg_sunset
            "light" -> R.drawable.widget_bg_light
            "matcha" -> R.drawable.widget_bg_matcha
            "kopi" -> R.drawable.widget_bg_kopi
            "sakura" -> R.drawable.widget_bg_sakura
            else -> R.drawable.widget_bg_dark
        }

        private fun updateWidget(context: Context, mgr: AppWidgetManager, widgetId: Int) {
            val views = RemoteViews(context.packageName, R.layout.widget_petanda)
            val store = LocalStore(context)
            val slots = store.loadSlots()
            val settings = store.loadSettings()
            val systemDark = (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
            val spec = resolveThemeSpec(settings.theme, systemDark)
            val now = getMalaysiaNow()

            views.setInt(R.id.widget_root, "setBackgroundResource", widgetBgForTheme(spec.id))
            views.setTextColor(R.id.widget_course_code, spec.widgetAccentColor)
            views.setTextColor(R.id.widget_class_name, spec.widgetTextColor)
            views.setTextColor(R.id.widget_time, spec.widgetTextColor)
            views.setTextColor(R.id.widget_empty_hint, spec.widgetMutedColor)
            views.setInt(R.id.widget_icon_time, "setColorFilter", spec.widgetAccentColor)
            views.setInt(R.id.widget_icon_location, "setColorFilter", spec.widgetMutedColor)
            views.setInt(R.id.widget_icon_lecturer, "setColorFilter", spec.widgetMutedColor)
            views.setInt(R.id.widget_refresh_btn, "setColorFilter", spec.widgetMutedColor)

            val nativeResult = PetandaNative.findNowAndNextSync(
                slotsJson = ScheduleSlot.listToJson(slots),
                day = now.day,
                minuteOfDay = now.minuteOfDay,
                parity = now.parity,
                dateStr = now.dateStr,
            ).getOrNull()?.let { obj ->
                NowNextResult(
                    current = obj.optJSONObject("current")?.let { ScheduleSlot.fromJson(it) },
                    next = obj.optJSONObject("next")?.let { ScheduleSlot.fromJson(it) },
                    nextDayOffset = if (obj.isNull("nextDayOffset")) null else obj.optInt("nextDayOffset"),
                    nextDayLabel = if (obj.isNull("nextDayLabel")) null else obj.optString("nextDayLabel"),
                )
            } ?: findNowAndNextKotlin(slots, now)

            val liveGreen = if (spec.isDark) Color.parseColor("#22C55E") else Color.parseColor("#15803D")

            val current = nativeResult.current
            val next = nativeResult.next

            when {
                current != null -> {
                    val leftMin = (current.endMin - now.minuteOfDay).coerceAtLeast(0)
                    val totalMin = (current.endMin - current.startMin).coerceAtLeast(1)
                    val elapsed = (now.minuteOfDay - current.startMin).coerceIn(0, totalMin)
                    val pct = ((elapsed * 100f) / totalMin).toInt().coerceIn(0, 100)

                    views.setTextViewText(R.id.widget_badge, "● LIVE · ${leftMin}m left")
                    views.setTextColor(R.id.widget_badge, liveGreen)
                    bindSlotDetails(views, current, spec.widgetTextColor, spec.widgetMutedColor)
                    views.setViewVisibility(R.id.widget_progress, View.VISIBLE)
                    views.setProgressBar(R.id.widget_progress, 100, pct, false)
                    views.setViewVisibility(R.id.widget_details_box, View.VISIBLE)
                    views.setViewVisibility(R.id.widget_empty_hint, View.GONE)
                }
                next != null -> {
                    val badgeText = if (nativeResult.nextDayOffset == 0) {
                        val minsUntil = (next.startMin - now.minuteOfDay).coerceAtLeast(0)
                        if (minsUntil <= 180) "NEXT · IN ${formatGapDuration(minsUntil).uppercase()}"
                        else "NEXT · TODAY"
                    } else {
                        "NEXT · ${(nativeResult.nextDayLabel ?: "UPCOMING").uppercase()}"
                    }
                    views.setTextViewText(R.id.widget_badge, badgeText)
                    views.setTextColor(R.id.widget_badge, spec.widgetAccentColor)
                    bindSlotDetails(views, next, spec.widgetTextColor, spec.widgetMutedColor)
                    views.setViewVisibility(R.id.widget_progress, View.GONE)
                    views.setViewVisibility(R.id.widget_details_box, View.VISIBLE)
                    views.setViewVisibility(R.id.widget_empty_hint, View.GONE)
                }
                else -> {
                    views.setTextViewText(R.id.widget_badge, "PETANDA")
                    views.setTextColor(R.id.widget_badge, spec.widgetAccentColor)
                    views.setViewVisibility(R.id.widget_course_code, View.GONE)
                    views.setTextViewText(R.id.widget_class_name, "No upcoming classes")
                    views.setViewVisibility(R.id.widget_details_box, View.GONE)
                    views.setViewVisibility(R.id.widget_empty_hint, View.VISIBLE)
                }
            }

            val launchIntent = Intent(context, MainActivity::class.java)
            val openPi = PendingIntent.getActivity(
                context,
                0,
                launchIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            views.setOnClickPendingIntent(R.id.widget_root, openPi)

            val refreshIntent = Intent(context, PetandaWidgetProvider::class.java).apply {
                action = WidgetRefreshScheduler.ACTION_WIDGET_REFRESH
            }
            val refreshPi = PendingIntent.getBroadcast(
                context,
                widgetId + 1000,
                refreshIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            views.setOnClickPendingIntent(R.id.widget_refresh_btn, refreshPi)

            mgr.updateAppWidget(widgetId, views)
        }

        private fun bindSlotDetails(
            views: RemoteViews,
            s: ScheduleSlot,
            textColor: Int,
            mutedColor: Int,
        ) {
            val codeLine = listOfNotNull(
                s.courseCode.ifBlank { null },
                s.group.ifBlank { null },
            ).joinToString(" · ")
            if (codeLine.isNotBlank()) {
                views.setTextViewText(R.id.widget_course_code, codeLine)
                views.setViewVisibility(R.id.widget_course_code, View.VISIBLE)
            } else {
                views.setViewVisibility(R.id.widget_course_code, View.GONE)
            }

            views.setTextViewText(
                R.id.widget_class_name,
                s.title.ifBlank { s.courseCode.ifBlank { "Class" } },
            )
            views.setTextViewText(
                R.id.widget_time,
                "${minToTime12(s.startMin)} – ${minToTime12(s.endMin)}",
            )

            val loc = s.venue.trim()
            views.setTextViewText(R.id.widget_location, loc.ifEmpty { "Location TBA" })
            views.setTextColor(R.id.widget_location, if (loc.isNotEmpty()) textColor else mutedColor)

            val lec = s.lecturer.trim()
            views.setTextViewText(R.id.widget_lecturer, lec.ifEmpty { "Lecturer TBA" })
            views.setTextColor(R.id.widget_lecturer, if (lec.isNotEmpty()) textColor else mutedColor)
        }
    }
}
