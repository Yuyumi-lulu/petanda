package com.petanda.app

import com.petanda.app.data.MYT_ZONE
import com.petanda.app.data.MalaysiaNow
import com.petanda.app.data.ScheduleSlot
import com.petanda.app.data.UserSettings
import com.petanda.app.data.findNowAndNextKotlin
import com.petanda.app.data.firestoreThemeBucket
import com.petanda.app.data.formatGapDuration
import com.petanda.app.data.getActiveDays
import com.petanda.app.data.isValidSlug
import com.petanda.app.data.normalizeConnectionMode
import com.petanda.app.data.normalizeThemeId
import com.petanda.app.data.sanitizeHttpUrl
import com.petanda.app.data.sanitizeSlug
import com.petanda.app.widget.WidgetRefreshScheduler
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZonedDateTime

class ModelSerializationTest {
    @Test
    fun slugValidationAndSanitization() {
        assertEquals("cs240-3a", sanitizeSlug("  CS240 / 3A!! "))
        assertTrue(isValidSlug("cs240-3a"))
        assertFalse(isValidSlug("ab"))
        assertFalse(isValidSlug("-bad-slug"))
    }

    @Test
    fun urlSanitizationRejectsUnsafeSchemes() {
        assertEquals("https://meet.google.com/abc", sanitizeHttpUrl("HTTPS://meet.google.com/abc"))
        assertEquals("", sanitizeHttpUrl("javascript:alert(1)"))
        assertEquals("", sanitizeHttpUrl("https://"))
    }

    @Test
    fun slotFirestoreMapMatchesSchemaConstraints() {
        val slot = ScheduleSlot(
            id = "s1",
            source = "custom",
            courseCode = "CSC404",
            day = 1,
            startMin = 480,
            endMin = 600,
            startDate = "2026-12-01",
            endDate = "2026-10-01",
            meetingUrl = "HTTP://example.com/room",
        )
        val map = slot.toFirestoreMap("uid-123")
        assertEquals("uid-123", map["ownerId"])
        assertEquals("http://example.com/room", map["meetingUrl"])
        assertEquals("", map["startDate"])
        assertEquals("", map["endDate"])
        assertEquals(1L, map["day"])
    }

    @Test
    fun connectionModeDefaultsAndNormalization() {
        assertEquals("auto", normalizeConnectionMode("weird"))
        assertEquals("server", normalizeConnectionMode("SERVER"))
        assertEquals("device", normalizeConnectionMode("device"))
        assertEquals("auto", UserSettings().connectionMode)
    }

    @Test
    fun gapFormattingAndWeekPresetDays() {
        assertEquals("1h 30m", formatGapDuration(90))
        assertEquals("2h", formatGapDuration(120))
        assertEquals("45m", formatGapDuration(45))
        val sunThu = getActiveDays("sun_thu", emptyList())
        assertEquals(listOf(0, 1, 2, 3, 4), sunThu)
        val withSat = getActiveDays("sun_thu", listOf(ScheduleSlot(day = 6)))
        assertTrue(withSat.contains(6))
    }

    @Test
    fun themesNormalizeAndBucketForFirestoreRules() {
        val allIds = listOf("oled", "cyber", "emerald_oled", "system", "dark", "light", "sunset", "matcha", "kopi", "sakura")
        allIds.forEach { id -> assertEquals(id, normalizeThemeId(id)) }
        assertEquals("system", normalizeThemeId("nonexistent"))

        listOf("dark", "oled", "cyber", "emerald_oled", "sunset").forEach { id ->
            assertEquals("dark", firestoreThemeBucket(id))
            val map = UserSettings(theme = id).toFirestoreMap("uid-1", "2027-01-02T00:00:00Z")
            assertEquals("dark", map["theme"])
        }
        listOf("light", "matcha", "kopi", "sakura").forEach { id ->
            assertEquals("light", firestoreThemeBucket(id))
            val map = UserSettings(theme = id).toFirestoreMap("uid-1", "2027-01-02T00:00:00Z")
            assertEquals("light", map["theme"])
        }
        assertEquals("system", firestoreThemeBucket("system"))
        // Custom local theme must not be clobbered by bucketed remote theme
        val preserved = UserSettings.fromMap(mapOf("theme" to "dark"), UserSettings(theme = "oled"))
        assertEquals("oled", preserved.theme)
    }

    @Test
    fun findNowAndNextTracksCurrentClassAndCarriesMetadata() {
        val monday = LocalDate.of(2027, 1, 4) // Monday
        val s1 = ScheduleSlot(
            id = "c1",
            courseCode = "ISP560",
            title = "Pembelajaran Mesin",
            day = 1,
            startMin = 480,
            endMin = 600,
            venue = "Bilik BK37",
            lecturer = "Dr. Aminah Hassan",
        )
        val s2 = ScheduleSlot(
            id = "c2",
            courseCode = "ISP568",
            title = "Sistem Logik Kabur",
            day = 1,
            startMin = 600,
            endMin = 720,
            venue = "DK1",
            lecturer = "En. Hakim",
        )

        val duringFirst = MalaysiaNow(1, 540, "2027-01-04", "9:00 AM", "odd", monday.atTime(9, 0).atZone(MYT_ZONE))
        val res1 = findNowAndNextKotlin(listOf(s1, s2), duringFirst)
        assertNotNull(res1.current)
        assertEquals("Pembelajaran Mesin", res1.current?.title)
        assertEquals("Bilik BK37", res1.current?.venue)
        assertEquals("Dr. Aminah Hassan", res1.current?.lecturer)
        assertEquals("c2", res1.next?.id)

        val atTransition = MalaysiaNow(1, 600, "2027-01-04", "10:00 AM", "odd", monday.atTime(10, 0).atZone(MYT_ZONE))
        val res2 = findNowAndNextKotlin(listOf(s1, s2), atTransition)
        assertEquals("c2", res2.current?.id)
        assertNull(res2.next)
    }

    @Test
    fun widgetSchedulerFiresAtExactStartAndEndBoundaries() {
        val monday = LocalDate.of(2027, 1, 4)
        val s1 = ScheduleSlot(id = "c1", day = 1, startMin = 480, endMin = 600) // 08:00 - 10:00

        // 07:57 -> class starts in 3m -> must fire at exact 08:00
        val beforeStart = monday.atTime(7, 57).atZone(MYT_ZONE)
        val expectedStart = monday.atTime(8, 0).atZone(MYT_ZONE).toInstant().toEpochMilli()
        assertEquals(expectedStart, WidgetRefreshScheduler.computeNextRefreshEpochMs(listOf(s1), beforeStart))

        // 09:00 -> live class with 60m left -> capped at +5m (09:05)
        val midClass = monday.atTime(9, 0).atZone(MYT_ZONE)
        val expectedTick = monday.atTime(9, 5).atZone(MYT_ZONE).toInstant().toEpochMilli()
        assertEquals(expectedTick, WidgetRefreshScheduler.computeNextRefreshEpochMs(listOf(s1), midClass))

        // 09:57 -> live class with 3m left -> must fire at exact 10:00
        val nearEnd = monday.atTime(9, 57).atZone(MYT_ZONE)
        val expectedEnd = monday.atTime(10, 0).atZone(MYT_ZONE).toInstant().toEpochMilli()
        assertEquals(expectedEnd, WidgetRefreshScheduler.computeNextRefreshEpochMs(listOf(s1), nearEnd))
    }
}
