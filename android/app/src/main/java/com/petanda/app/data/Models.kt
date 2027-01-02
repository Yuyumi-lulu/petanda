package com.petanda.app.data

import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.ZonedDateTime
import java.time.ZoneId
import java.time.temporal.WeekFields
import java.util.Locale
import java.util.UUID

val DAY_NAMES = listOf("Sunday", "Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday")
val DAY_SHORT = listOf("Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat")
val COLOR_SWATCHES = listOf(
    "#2563eb", "#0ea5e9", "#0d9488", "#16a34a", "#65a30d", "#d97706",
    "#ea580c", "#dc2626", "#db2777", "#7c3aed", "#4f46e5", "#475569",
)
val MYT_ZONE: ZoneId = ZoneId.of("Asia/Kuala_Lumpur")

private val SLUG_REGEX = Regex("^[a-z0-9][a-z0-9-]{1,46}[a-z0-9]$")
private val HEX_REGEX = Regex("^#[0-9a-fA-F]{6}$")
private val HTTP_URL_REGEX = Regex("^https?://[^\\s/]+(/\\S*)?$", RegexOption.IGNORE_CASE)

fun nowIsoUtc(): String = Instant.now().toString()

fun sanitizeSlug(raw: String): String =
    raw.lowercase(Locale.ROOT)
        .trim()
        .replace(Regex("[^a-z0-9-]+"), "-")
        .replace(Regex("-+"), "-")
        .trim('-')
        .take(48)

fun isValidSlug(s: String): Boolean = SLUG_REGEX.matches(s)

fun sanitizeHex(raw: String, fallback: String = "#2563eb"): String {
    val t = raw.trim()
    return if (HEX_REGEX.matches(t)) t else fallback
}

fun sanitizeHttpUrl(raw: String): String {
    val t = raw.trim()
    if (t.isEmpty()) return ""
    return if (HTTP_URL_REGEX.matches(t)) {
        t.replace(Regex("^https?://", RegexOption.IGNORE_CASE)) { it.value.lowercase(Locale.ROOT) }
            .take(500)
    } else ""
}

fun normalizeSessionType(raw: String): String {
    return when (raw.lowercase(Locale.ROOT).trim()) {
        "lecture", "tutorial", "lab", "exam", "custom" -> raw.lowercase(Locale.ROOT).trim()
        else -> "lecture"
    }
}

fun minToTime12(min: Int): String {
    val c = min.coerceIn(0, 1440)
    val h24 = (c / 60) % 24
    val m = c % 60
    val suf = if (h24 >= 12) "PM" else "AM"
    val h12 = if (h24 % 12 == 0) 12 else h24 % 12
    return String.format(Locale.US, "%d:%02d %s", h12, m, suf)
}

fun minToTime24(min: Int): String {
    val c = min.coerceIn(0, 1440)
    return String.format(Locale.US, "%02d:%02d", c / 60, c % 60)
}

fun formatDuration(startMin: Int, endMin: Int): String {
    val diff = (endMin - startMin).coerceAtLeast(0)
    val h = diff / 60
    val m = diff % 60
    return when {
        h > 0 && m > 0 -> "${h}h ${m}m"
        h > 0 -> "${h}h"
        else -> "${m}m"
    }
}

fun formatGapDuration(minutes: Int): String {
    val diff = minutes.coerceAtLeast(0)
    val h = diff / 60
    val m = diff % 60
    return when {
        h > 0 && m > 0 -> "${h}h ${m}m"
        h > 0 -> "${h}h"
        else -> "${m}m"
    }
}

fun getDaysForPreset(preset: String): List<Int> = when (preset) {
    "sun_thu" -> listOf(0, 1, 2, 3, 4)
    "full_week" -> listOf(1, 2, 3, 4, 5, 6, 0)
    else -> listOf(1, 2, 3, 4, 5)
}

fun getActiveDays(preset: String, slots: List<ScheduleSlot>): List<Int> {
    val days = getDaysForPreset(preset).toMutableList()
    for (s in slots) {
        if (s.day in 0..6 && s.day !in days) days.add(s.day)
    }
    return days
}

fun sourceLabel(source: String): String = when (source) {
    "uitm_matric" -> "UiTM · MyStudent"
    "uitm_icress" -> "UiTM · iCRESS"
    "imported_site" -> "Imported Site"
    else -> "Custom"
}

fun sourceCategory(source: String): String = when (source) {
    "uitm_matric", "uitm_icress" -> "uitm"
    "imported_site" -> "imported"
    else -> "custom"
}

data class MalaysiaNow(
    val day: Int,
    val minuteOfDay: Int,
    val dateStr: String,
    val timeLabel: String,
    val parity: String,
    val zoned: ZonedDateTime,
)

fun getMalaysiaNow(): MalaysiaNow {
    val z = ZonedDateTime.now(MYT_ZONE)
    val day = z.dayOfWeek.value % 7 // Sunday = 0, Monday = 1 .. Saturday = 6
    val minute = z.hour * 60 + z.minute
    val dateStr = String.format(Locale.US, "%04d-%02d-%02d", z.year, z.monthValue, z.dayOfMonth)
    val weekNum = z.get(WeekFields.ISO.weekOfWeekBasedYear())
    val parity = if (weekNum % 2 == 1) "odd" else "even"
    return MalaysiaNow(
        day = day,
        minuteOfDay = minute,
        dateStr = dateStr,
        timeLabel = minToTime12(minute),
        parity = parity,
        zoned = z,
    )
}

data class ScheduleSlot(
    val id: String = UUID.randomUUID().toString(),
    val ownerId: String = "",
    val source: String = "custom",
    val sourceRef: String = "My Site",
    val externalKey: String = "",
    val courseCode: String = "",
    val title: String = "",
    val group: String = "",
    val sessionType: String = "custom",
    val day: Int = 1,
    val startMin: Int = 480,
    val endMin: Int = 600,
    val venue: String = "",
    val lecturer: String = "",
    val weekParity: String = "all",
    val startDate: String = "",
    val endDate: String = "",
    val color: String = "#2563eb",
    val notes: String = "",
    val meetingUrl: String = "",
    val isPrivate: Boolean = false,
    val userLocked: Boolean = false,
    val createdAt: String = nowIsoUtc(),
    val updatedAt: String = nowIsoUtc(),
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("ownerId", ownerId)
        put("source", source)
        put("sourceRef", sourceRef.take(120))
        put("externalKey", externalKey.take(200))
        put("courseCode", courseCode.take(40))
        put("title", title.take(140))
        put("group", group.take(60))
        put("sessionType", normalizeSessionType(sessionType))
        put("day", day.coerceIn(0, 6))
        put("startMin", startMin.coerceIn(0, 1439))
        put("endMin", endMin.coerceIn((startMin + 1).coerceAtMost(1440), 1440))
        put("venue", venue.take(120))
        put("lecturer", lecturer.take(140))
        put("weekParity", if (weekParity in listOf("all", "odd", "even")) weekParity else "all")
        put("startDate", startDate.take(10))
        put("endDate", endDate.take(10))
        put("color", sanitizeHex(color))
        put("notes", notes.take(1000))
        put("meetingUrl", sanitizeHttpUrl(meetingUrl))
        put("isPrivate", isPrivate)
        put("userLocked", userLocked)
        put("createdAt", createdAt)
        put("updatedAt", updatedAt)
    }

    fun toExportJson(): JSONObject = JSONObject().apply {
        put("course_code", courseCode)
        put("title", title)
        put("group", group)
        put("session_type", normalizeSessionType(sessionType))
        put("day", day.coerceIn(0, 6))
        put("start_min", startMin.coerceIn(0, 1439))
        put("end_min", endMin.coerceIn((startMin + 1).coerceAtMost(1440), 1440))
        put("venue", venue)
        put("lecturer", lecturer)
        put("week_parity", weekParity)
        put("start_date", startDate)
        put("end_date", endDate)
        put("color", sanitizeHex(color))
        put("notes", notes)
        put("meeting_url", sanitizeHttpUrl(meetingUrl))
    }

    fun toFirestoreMap(uid: String): Map<String, Any> {
        val sd = startDate.take(10)
        val ed = endDate.take(10)
        val safeSd = if (sd.isNotEmpty() && ed.isNotEmpty() && sd > ed) "" else sd
        val safeEd = if (sd.isNotEmpty() && ed.isNotEmpty() && sd > ed) "" else ed
        val sMin = startMin.coerceIn(0, 1439)
        val eMin = endMin.coerceIn(sMin + 1, 1440)
        return mapOf(
            "ownerId" to uid,
            "source" to if (source in listOf("uitm_matric", "uitm_icress", "custom", "imported_site")) source else "custom",
            "sourceRef" to sourceRef.take(120),
            "externalKey" to externalKey.take(200),
            "courseCode" to courseCode.take(40),
            "title" to title.take(140),
            "group" to group.take(60),
            "sessionType" to normalizeSessionType(sessionType),
            "day" to day.coerceIn(0, 6).toLong(),
            "startMin" to sMin.toLong(),
            "endMin" to eMin.toLong(),
            "venue" to venue.take(120),
            "lecturer" to lecturer.take(140),
            "weekParity" to if (weekParity in listOf("all", "odd", "even")) weekParity else "all",
            "startDate" to safeSd,
            "endDate" to safeEd,
            "color" to sanitizeHex(color),
            "notes" to notes.take(1000),
            "meetingUrl" to sanitizeHttpUrl(meetingUrl),
            "isPrivate" to isPrivate,
            "userLocked" to userLocked,
            "createdAt" to createdAt.ifEmpty { nowIsoUtc() },
            "updatedAt" to updatedAt.ifEmpty { nowIsoUtc() },
        )
    }

    fun toPublicFirestoreMap(uid: String, nowIso: String): Map<String, Any> {
        val sd = startDate.take(10)
        val ed = endDate.take(10)
        val safeSd = if (sd.isNotEmpty() && ed.isNotEmpty() && sd > ed) "" else sd
        val safeEd = if (sd.isNotEmpty() && ed.isNotEmpty() && sd > ed) "" else ed
        val sMin = startMin.coerceIn(0, 1439)
        val eMin = endMin.coerceIn(sMin + 1, 1440)
        return mapOf(
            "ownerId" to uid,
            "courseCode" to courseCode.take(40),
            "title" to title.take(140),
            "group" to group.take(60),
            "sessionType" to normalizeSessionType(sessionType),
            "day" to day.coerceIn(0, 6).toLong(),
            "startMin" to sMin.toLong(),
            "endMin" to eMin.toLong(),
            "venue" to venue.take(120),
            "lecturer" to lecturer.take(140),
            "weekParity" to if (weekParity in listOf("all", "odd", "even")) weekParity else "all",
            "startDate" to safeSd,
            "endDate" to safeEd,
            "color" to sanitizeHex(color),
            "notes" to notes.take(1000),
            "meetingUrl" to sanitizeHttpUrl(meetingUrl),
            "source" to if (source in listOf("uitm_matric", "uitm_icress", "custom", "imported_site")) source else "custom",
            "createdAt" to nowIso,
            "updatedAt" to nowIso,
        )
    }

    companion object {
        fun fromJson(obj: JSONObject): ScheduleSlot = ScheduleSlot(
            id = obj.optString("id").ifEmpty { UUID.randomUUID().toString() },
            ownerId = obj.optString("ownerId", ""),
            source = obj.optString("source", "custom"),
            sourceRef = obj.optString("sourceRef", ""),
            externalKey = obj.optString("externalKey", ""),
            courseCode = obj.optString("courseCode", ""),
            title = obj.optString("title", ""),
            group = obj.optString("group", ""),
            sessionType = normalizeSessionType(obj.optString("sessionType", "lecture")),
            day = obj.optInt("day", 1).coerceIn(0, 6),
            startMin = obj.optInt("startMin", 480).coerceIn(0, 1439),
            endMin = obj.optInt("endMin", 600).coerceIn(1, 1440),
            venue = obj.optString("venue", ""),
            lecturer = obj.optString("lecturer", ""),
            weekParity = obj.optString("weekParity", "all"),
            startDate = obj.optString("startDate", ""),
            endDate = obj.optString("endDate", ""),
            color = sanitizeHex(obj.optString("color", "#2563eb")),
            notes = obj.optString("notes", ""),
            meetingUrl = obj.optString("meetingUrl", ""),
            isPrivate = obj.optBoolean("isPrivate", false),
            userLocked = obj.optBoolean("userLocked", false),
            createdAt = obj.optString("createdAt").ifEmpty { nowIsoUtc() },
            updatedAt = obj.optString("updatedAt").ifEmpty { nowIsoUtc() },
        )

        fun fromMap(id: String, map: Map<String, Any?>): ScheduleSlot = ScheduleSlot(
            id = id,
            ownerId = map["ownerId"] as? String ?: "",
            source = map["source"] as? String ?: "custom",
            sourceRef = map["sourceRef"] as? String ?: "",
            externalKey = map["externalKey"] as? String ?: "",
            courseCode = map["courseCode"] as? String ?: "",
            title = map["title"] as? String ?: "",
            group = map["group"] as? String ?: "",
            sessionType = normalizeSessionType(map["sessionType"] as? String ?: "lecture"),
            day = (map["day"] as? Number)?.toInt()?.coerceIn(0, 6) ?: 1,
            startMin = (map["startMin"] as? Number)?.toInt()?.coerceIn(0, 1439) ?: 480,
            endMin = (map["endMin"] as? Number)?.toInt()?.coerceIn(1, 1440) ?: 600,
            venue = map["venue"] as? String ?: "",
            lecturer = map["lecturer"] as? String ?: "",
            weekParity = map["weekParity"] as? String ?: "all",
            startDate = map["startDate"] as? String ?: "",
            endDate = map["endDate"] as? String ?: "",
            color = sanitizeHex(map["color"] as? String ?: "#2563eb"),
            notes = map["notes"] as? String ?: "",
            meetingUrl = map["meetingUrl"] as? String ?: "",
            isPrivate = map["isPrivate"] as? Boolean ?: false,
            userLocked = map["userLocked"] as? Boolean ?: false,
            createdAt = map["createdAt"] as? String ?: nowIsoUtc(),
            updatedAt = map["updatedAt"] as? String ?: nowIsoUtc(),
        )

        fun listToJson(list: List<ScheduleSlot>): String {
            val arr = JSONArray()
            for (s in list) arr.put(s.toJson())
            return arr.toString()
        }

        fun listFromJson(raw: String): List<ScheduleSlot> {
            val arr = JSONArray(raw)
            return buildList {
                for (i in 0 until arr.length()) {
                    add(fromJson(arr.getJSONObject(i)))
                }
            }
        }
    }
}

data class UserSettings(
    val weekPreset: String = "mon_fri",
    val theme: String = "system",
    val timezone: String = "Asia/Kuala_Lumpur",
    val saveMatric: Boolean = false,
    val savedMatricNo: String = "",
    val lastCampusCode: String = "",
    val lastFacultyCode: String = "",
    val lastUitmSyncAt: String = "",
    val remindersEnabled: Boolean = true,
    val reminderLeadMinutes: Int = 15,
    val connectionMode: String = "auto", // auto | server | device
    val ambientGlow: Boolean = true,
    val createdAt: String = "",
    val updatedAt: String = "",
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("weekPreset", weekPreset)
        put("theme", normalizeThemeId(theme))
        put("timezone", timezone)
        put("saveMatric", saveMatric)
        put("savedMatricNo", if (saveMatric) savedMatricNo else "")
        put("lastCampusCode", lastCampusCode)
        put("lastFacultyCode", lastFacultyCode)
        put("lastUitmSyncAt", lastUitmSyncAt)
        put("remindersEnabled", remindersEnabled)
        put("reminderLeadMinutes", reminderLeadMinutes)
        put("connectionMode", normalizeConnectionMode(connectionMode))
        put("ambientGlow", ambientGlow)
        put("createdAt", createdAt)
        put("updatedAt", updatedAt)
    }

    fun toFirestoreMap(uid: String, nowIso: String): Map<String, Any> {
        val cleanMatric = if (saveMatric && Regex("^[0-9]{6,24}$").matches(savedMatricNo)) savedMatricNo else ""
        val actualSave = saveMatric && cleanMatric.isNotEmpty()
        return mapOf(
            "ownerId" to uid,
            "weekPreset" to if (weekPreset in listOf("mon_fri", "sun_thu", "full_week")) weekPreset else "mon_fri",
            "theme" to firestoreThemeBucket(theme),
            "timezone" to "Asia/Kuala_Lumpur",
            "saveMatric" to actualSave,
            "savedMatricNo" to cleanMatric,
            "lastCampusCode" to lastCampusCode.take(24),
            "lastFacultyCode" to lastFacultyCode.take(24),
            "lastUitmSyncAt" to lastUitmSyncAt.take(40),
            "createdAt" to createdAt.ifEmpty { nowIso },
            "updatedAt" to nowIso,
        )
    }

    companion object {
        fun fromJson(obj: JSONObject): UserSettings = UserSettings(
            weekPreset = obj.optString("weekPreset", "mon_fri"),
            theme = normalizeThemeId(obj.optString("theme", "system")),
            timezone = obj.optString("timezone", "Asia/Kuala_Lumpur"),
            saveMatric = obj.optBoolean("saveMatric", false),
            savedMatricNo = obj.optString("savedMatricNo", ""),
            lastCampusCode = obj.optString("lastCampusCode", ""),
            lastFacultyCode = obj.optString("lastFacultyCode", ""),
            lastUitmSyncAt = obj.optString("lastUitmSyncAt", ""),
            remindersEnabled = obj.optBoolean("remindersEnabled", true),
            reminderLeadMinutes = obj.optInt("reminderLeadMinutes", 15).coerceIn(5, 60),
            connectionMode = normalizeConnectionMode(obj.optString("connectionMode", "auto")),
            ambientGlow = obj.optBoolean("ambientGlow", true),
            createdAt = obj.optString("createdAt", ""),
            updatedAt = obj.optString("updatedAt", ""),
        )

        fun fromMap(map: Map<String, Any?>, local: UserSettings): UserSettings {
            val remoteTheme = map["theme"] as? String
            val resolvedTheme = when {
                local.theme !in listOf("system", "light", "dark") -> normalizeThemeId(local.theme)
                remoteTheme != null -> normalizeThemeId(remoteTheme)
                else -> normalizeThemeId(local.theme)
            }
            return local.copy(
                weekPreset = map["weekPreset"] as? String ?: local.weekPreset,
                theme = resolvedTheme,
                timezone = map["timezone"] as? String ?: local.timezone,
                saveMatric = map["saveMatric"] as? Boolean ?: local.saveMatric,
                savedMatricNo = map["savedMatricNo"] as? String ?: local.savedMatricNo,
                lastCampusCode = map["lastCampusCode"] as? String ?: local.lastCampusCode,
                lastFacultyCode = map["lastFacultyCode"] as? String ?: local.lastFacultyCode,
                lastUitmSyncAt = map["lastUitmSyncAt"] as? String ?: local.lastUitmSyncAt,
                createdAt = map["createdAt"] as? String ?: local.createdAt,
                updatedAt = map["updatedAt"] as? String ?: local.updatedAt,
            )
        }
    }
}

private val VALID_THEME_IDS = setOf(
    "oled", "cyber", "emerald_oled", "system", "dark",
    "light", "sunset", "matcha", "kopi", "sakura",
)

fun normalizeThemeId(raw: String): String {
    val clean = raw.lowercase(Locale.ROOT).trim()
    return if (clean in VALID_THEME_IDS) clean else "system"
}

fun firestoreThemeBucket(themeId: String): String = when (normalizeThemeId(themeId)) {
    "system" -> "system"
    "dark", "oled", "cyber", "emerald_oled", "sunset" -> "dark"
    else -> "light"
}

fun normalizeConnectionMode(raw: String): String = when (raw.lowercase(Locale.ROOT).trim()) {
    "server", "device" -> raw.lowercase(Locale.ROOT).trim()
    else -> "auto"
}

private fun slotMatchesParityAndDate(slot: ScheduleSlot, parity: String, dateStr: String): Boolean {
    if (slot.weekParity.isNotEmpty() && slot.weekParity != "all" && parity.isNotEmpty() && slot.weekParity != parity) {
        return false
    }
    if (dateStr.isNotEmpty()) {
        if (slot.startDate.isNotEmpty() && dateStr < slot.startDate) return false
        if (slot.endDate.isNotEmpty() && dateStr > slot.endDate) return false
    }
    return true
}

fun findNowAndNextKotlin(slots: List<ScheduleSlot>, now: MalaysiaNow): NowNextResult {
    val todaySlots = slots.filter { s ->
        s.day == now.day &&
            s.startMin < s.endMin &&
            s.endMin <= 1440 &&
            slotMatchesParityAndDate(s, now.parity, now.dateStr)
    }.sortedWith(compareBy({ it.startMin }, { it.endMin }))

    val current = todaySlots.firstOrNull { s ->
        s.startMin <= now.minuteOfDay && now.minuteOfDay < s.endMin
    }
    val nextToday = todaySlots.firstOrNull { s -> s.startMin > now.minuteOfDay }

    if (current != null || nextToday != null) {
        return NowNextResult(
            current = current,
            next = nextToday,
            nextDayOffset = if (nextToday != null) 0 else null,
            nextDayLabel = if (nextToday != null) "Today" else null,
        )
    }

    val baseDate = now.zoned.toLocalDate()
    for (offset in 1..7) {
        val candidateDate = baseDate.plusDays(offset.toLong())
        val targetDay = (now.day + offset) % 7
        val dateStr = String.format(Locale.US, "%04d-%02d-%02d", candidateDate.year, candidateDate.monthValue, candidateDate.dayOfMonth)
        val weekNum = candidateDate.get(WeekFields.ISO.weekOfWeekBasedYear())
        val parity = if (weekNum % 2 == 1) "odd" else "even"
        val dayMatches = slots.filter { s ->
            s.day == targetDay &&
                s.startMin < s.endMin &&
                s.endMin <= 1440 &&
                slotMatchesParityAndDate(s, parity, dateStr)
        }.sortedWith(compareBy({ it.startMin }, { it.endMin }))
        val first = dayMatches.firstOrNull()
        if (first != null) {
            return NowNextResult(
                current = null,
                next = first,
                nextDayOffset = offset,
                nextDayLabel = if (offset == 1) "Tomorrow" else DAY_NAMES[targetDay],
            )
        }
    }

    return NowNextResult()
}

data class PublishedSite(
    val ownerId: String = "",
    val slug: String = "",
    val siteTitle: String = "",
    val subtitle: String = "",
    val authorLabel: String = "",
    val accentColor: String = "#2563eb",
    val themeMode: String = "system",
    val weekPreset: String = "mon_fri",
    val publishMode: String = "merged",
    val allowImport: Boolean = true,
    val isPublished: Boolean = true,
    val createdAt: String = "",
    val updatedAt: String = "",
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("ownerId", ownerId)
        put("slug", slug)
        put("siteTitle", siteTitle)
        put("subtitle", subtitle)
        put("authorLabel", authorLabel)
        put("accentColor", sanitizeHex(accentColor))
        put("themeMode", themeMode)
        put("weekPreset", weekPreset)
        put("publishMode", publishMode)
        put("allowImport", allowImport)
        put("isPublished", isPublished)
        put("createdAt", createdAt)
        put("updatedAt", updatedAt)
    }

    fun toFirestoreMap(uid: String, nowIso: String): Map<String, Any> = mapOf(
        "ownerId" to uid,
        "slug" to slug,
        "siteTitle" to siteTitle.trim().ifEmpty { "Petanda Timetable" }.take(80),
        "subtitle" to subtitle.trim().take(200),
        "authorLabel" to authorLabel.trim().take(60),
        "accentColor" to sanitizeHex(accentColor),
        "themeMode" to if (themeMode in listOf("system", "light", "dark")) themeMode else "system",
        "weekPreset" to if (weekPreset in listOf("mon_fri", "sun_thu", "full_week")) weekPreset else "mon_fri",
        "publishMode" to if (publishMode in listOf("merged", "custom_only")) publishMode else "merged",
        "allowImport" to allowImport,
        "isPublished" to isPublished,
        "createdAt" to createdAt.ifEmpty { nowIso },
        "updatedAt" to nowIso,
    )

    companion object {
        fun fromJson(obj: JSONObject): PublishedSite = PublishedSite(
            ownerId = obj.optString("ownerId", ""),
            slug = obj.optString("slug", ""),
            siteTitle = obj.optString("siteTitle", ""),
            subtitle = obj.optString("subtitle", ""),
            authorLabel = obj.optString("authorLabel", ""),
            accentColor = sanitizeHex(obj.optString("accentColor", "#2563eb")),
            themeMode = obj.optString("themeMode", "system"),
            weekPreset = obj.optString("weekPreset", "mon_fri"),
            publishMode = obj.optString("publishMode", "merged"),
            allowImport = obj.optBoolean("allowImport", true),
            isPublished = obj.optBoolean("isPublished", true),
            createdAt = obj.optString("createdAt", ""),
            updatedAt = obj.optString("updatedAt", ""),
        )

        fun fromMap(map: Map<String, Any?>): PublishedSite = PublishedSite(
            ownerId = map["ownerId"] as? String ?: "",
            slug = map["slug"] as? String ?: "",
            siteTitle = map["siteTitle"] as? String ?: "",
            subtitle = map["subtitle"] as? String ?: "",
            authorLabel = map["authorLabel"] as? String ?: "",
            accentColor = sanitizeHex(map["accentColor"] as? String ?: "#2563eb"),
            themeMode = map["themeMode"] as? String ?: "system",
            weekPreset = map["weekPreset"] as? String ?: "mon_fri",
            publishMode = map["publishMode"] as? String ?: "merged",
            allowImport = map["allowImport"] as? Boolean ?: true,
            isPublished = map["isPublished"] as? Boolean ?: true,
            createdAt = map["createdAt"] as? String ?: "",
            updatedAt = map["updatedAt"] as? String ?: "",
        )
    }
}

data class Campus(val code: String, val fullname: String, val needsFaculty: Boolean)
data class Faculty(val code: String, val fullname: String)
data class SubjectItem(val subject: String, val path: String)
data class NormalizedSlotItem(
    val rawJson: JSONObject,
    val courseCode: String,
    val title: String,
    val group: String,
    val sessionType: String,
    val day: Int,
    val startMin: Int,
    val endMin: Int,
    val venue: String,
    val lecturer: String,
    val externalKey: String,
) {
    fun toNormalizedJson(): JSONObject = JSONObject(rawJson.toString()).apply {
        put("course_code", courseCode)
        put("title", title)
        put("group", group)
        put("session_type", normalizeSessionType(sessionType))
        put("day", day.coerceIn(0, 6))
        put("start_min", startMin.coerceIn(0, 1439))
        put("end_min", endMin.coerceIn((startMin + 1).coerceAtMost(1440), 1440))
        put("venue", venue)
        put("lecturer", lecturer)
        put("external_key", externalKey)
        if (!has("source")) put("source", "custom")
        if (!has("source_ref")) put("source_ref", "Generator")
    }

    companion object {
        fun fromJson(obj: JSONObject): NormalizedSlotItem = NormalizedSlotItem(
            rawJson = obj,
            courseCode = obj.optString("course_code", ""),
            title = obj.optString("title", ""),
            group = obj.optString("group", ""),
            sessionType = obj.optString("session_type", "lecture"),
            day = obj.optInt("day", 1),
            startMin = obj.optInt("start_min", 480),
            endMin = obj.optInt("end_min", 600),
            venue = obj.optString("venue", ""),
            lecturer = obj.optString("lecturer", ""),
            externalKey = obj.optString("external_key", ""),
        )
    }
}

data class GroupBundle(val group: String, val sessions: List<NormalizedSlotItem>) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("group", group)
        put("sessions", JSONArray().apply { sessions.forEach { put(it.toNormalizedJson()) } })
    }

    companion object {
        fun fromJson(obj: JSONObject): GroupBundle {
            val arr = obj.optJSONArray("sessions") ?: JSONArray()
            val list = buildList {
                for (i in 0 until arr.length()) add(NormalizedSlotItem.fromJson(arr.getJSONObject(i)))
            }
            return GroupBundle(obj.optString("group", ""), list)
        }
    }
}

data class GeneratorCourseInput(
    val courseCode: String,
    val title: String = "",
    val groups: List<GroupBundle>,
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("courseCode", courseCode.trim().uppercase(Locale.ROOT))
        put("title", title)
        put("groups", JSONArray().apply { groups.forEach { put(it.toJson()) } })
    }

    companion object {
        fun fromJson(obj: JSONObject): GeneratorCourseInput {
            val arr = obj.optJSONArray("groups") ?: JSONArray()
            val list = buildList {
                for (i in 0 until arr.length()) add(GroupBundle.fromJson(arr.getJSONObject(i)))
            }
            return GeneratorCourseInput(
                courseCode = obj.optString("courseCode", obj.optString("course_code", "")),
                title = obj.optString("title", ""),
                groups = list,
            )
        }

        fun listToJson(list: List<GeneratorCourseInput>): String =
            JSONArray().apply { list.forEach { put(it.toJson()) } }.toString()

        fun listFromJson(raw: String): List<GeneratorCourseInput> {
            val arr = JSONArray(raw)
            return buildList {
                for (i in 0 until arr.length()) add(fromJson(arr.getJSONObject(i)))
            }
        }
    }
}

data class GeneratedOption(
    val rank: Int,
    val score: Int,
    val campusDays: Int,
    val freeDays: List<Int>,
    val earliestStartMin: Int,
    val totalGapMin: Int,
    val selections: Map<String, String>,
    val slots: List<ScheduleSlot>,
) {
    companion object {
        fun fromJson(obj: JSONObject): GeneratedOption {
            val freeArr = obj.optJSONArray("freeDays") ?: JSONArray()
            val freeList = buildList {
                for (i in 0 until freeArr.length()) add(freeArr.getInt(i))
            }
            val selObj = obj.optJSONObject("selections") ?: JSONObject()
            val selMap = buildMap {
                val keys = selObj.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    put(k, selObj.optString(k, ""))
                }
            }
            val slotsArr = obj.optJSONArray("slots") ?: JSONArray()
            val slotList = buildList {
                for (i in 0 until slotsArr.length()) add(ScheduleSlot.fromJson(slotsArr.getJSONObject(i)))
            }
            return GeneratedOption(
                rank = obj.optInt("rank", 1),
                score = obj.optInt("score", 0),
                campusDays = obj.optInt("campusDays", 0),
                freeDays = freeList,
                earliestStartMin = obj.optInt("earliestStartMin", 480),
                totalGapMin = obj.optInt("totalGapMin", 0),
                selections = selMap,
                slots = slotList,
            )
        }
    }
}

fun wallpaperOptionsToJson(opts: WallpaperOptions): JSONObject = JSONObject().apply {
    put("title", opts.title)
    put("subtitle", opts.subtitle)
    put("paletteId", opts.paletteId)
    put("weekPreset", opts.weekPreset)
    put("showVenue", opts.showVenue)
    put("showLecturer", opts.showLecturer)
    put("showTimeLabels", opts.showTimeLabels)
    put("lockScreenSafeTop", opts.lockScreenSafeTop)
}

fun wallpaperOptionsFromJson(obj: JSONObject): WallpaperOptions = WallpaperOptions(
    title = obj.optString("title", "My Timetable"),
    subtitle = obj.optString("subtitle", "UiTM Semester Schedule"),
    paletteId = obj.optString("paletteId", "midnight"),
    weekPreset = obj.optString("weekPreset", "mon_fri"),
    showVenue = obj.optBoolean("showVenue", true),
    showLecturer = obj.optBoolean("showLecturer", false),
    showTimeLabels = obj.optBoolean("showTimeLabels", true),
    lockScreenSafeTop = obj.optBoolean("lockScreenSafeTop", true),
)

data class ConflictReport(
    val conflictIds: Set<String> = emptySet(),
    val summary: String = "",
    val pairCount: Int = 0,
)

data class NowNextResult(
    val current: ScheduleSlot? = null,
    val next: ScheduleSlot? = null,
    val nextDayOffset: Int? = null,
    val nextDayLabel: String? = null,
)

fun sampleSlots(): List<ScheduleSlot> = listOf(
    ScheduleSlot(
        id = "sample-1",
        source = "uitm_icress",
        sourceRef = "Sample UiTM",
        externalKey = "sample|CSC404|1",
        courseCode = "CSC404",
        title = "Programming II",
        group = "CS2403A",
        sessionType = "lecture",
        day = 1,
        startMin = 480,
        endMin = 600,
        venue = "DK1",
        lecturer = "Dr. Aminah Hassan",
        color = "#3b5bff",
        notes = "Sample class — import yours from the Generator tab.",
    ),
    ScheduleSlot(
        id = "sample-2",
        source = "uitm_icress",
        sourceRef = "Sample UiTM",
        externalKey = "sample|ITT400|1",
        courseCode = "ITT400",
        title = "Intro to Data Comm & Networking",
        group = "CS2403A",
        sessionType = "lab",
        day = 1,
        startMin = 660,
        endMin = 780,
        venue = "MK4",
        lecturer = "En. Hakim Razak",
        color = "#0d9488",
        notes = "Bring laptop with Packet Tracer.",
    ),
    ScheduleSlot(
        id = "sample-3",
        source = "custom",
        sourceRef = "Personal",
        courseCode = "STUDY",
        title = "Group FYP Discussion",
        group = "Team B",
        sessionType = "custom",
        day = 3,
        startMin = 840,
        endMin = 930,
        venue = "Perpustakaan PTAR",
        weekParity = "odd",
        color = "#7c3aed",
        isPrivate = true,
    ),
    ScheduleSlot(
        id = "sample-4",
        source = "uitm_matric",
        sourceRef = "Sample UiTM",
        externalKey = "sample|MAT421|1",
        courseCode = "MAT421",
        title = "Calculus I",
        group = "CS2403A",
        sessionType = "tutorial",
        day = 4,
        startMin = 540,
        endMin = 660,
        venue = "BK203",
        lecturer = "Pn. Noraini Salleh",
        color = "#d97706",
    ),
)
