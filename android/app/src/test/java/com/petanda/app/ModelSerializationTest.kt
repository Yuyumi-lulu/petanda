package com.petanda.app

import com.petanda.app.data.ScheduleSlot
import com.petanda.app.data.isValidSlug
import com.petanda.app.data.sanitizeHttpUrl
import com.petanda.app.data.sanitizeSlug
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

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
            endDate = "2026-10-01", // reversed date order
            meetingUrl = "HTTP://example.com/room",
        )
        val map = slot.toFirestoreMap("uid-123")
        assertEquals("uid-123", map["ownerId"])
        assertEquals("http://example.com/room", map["meetingUrl"])
        assertEquals("", map["startDate"])
        assertEquals("", map["endDate"])
        assertEquals(1L, map["day"])
    }
}
