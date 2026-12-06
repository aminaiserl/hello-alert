package com.amina.helloAlert.incidents.application

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.Instant
import java.util.UUID

/** Shared behavioural contract for every [TimelineStore] implementation. */
abstract class TimelineStoreContract {
    protected abstract val store: TimelineStore

    protected abstract fun givenIncident(): UUID

    protected abstract fun givenUser(): UUID

    private val at = Instant.parse("2026-12-04T10:00:00Z")

    @Test
    fun `appends entries with increasing sequence and JSON details`() {
        val incident = givenIncident()
        val actor = givenUser()
        val details =
            mapOf(
                "from" to "OPEN",
                "to" to "INVESTIGATING",
                "count" to 2,
                "flag" to true,
                "none" to null,
                "list" to listOf("a", "b"),
            )

        val first = store.append(incident, NewTimelineEntry("STATUS_CHANGED", actor, "Status changed", details, at))
        val second = store.append(incident, NewTimelineEntry("NOTE", null, "System note", occurredAt = at))

        assertEquals(incident, first.incidentId)
        assertEquals("STATUS_CHANGED", first.type)
        assertEquals(actor, first.actorId)
        assertEquals(details, first.details)
        assertTrue(second.sequence > first.sequence)
        assertEquals(emptyMap<String, Any?>(), second.details)
        assertEquals(listOf(first, second), store.list(incident))
    }

    @Test
    fun `returns the entry as stored, with the occurrence time at microsecond precision`() {
        val incident = givenIncident()

        val entry = store.append(incident, NewTimelineEntry("NOTE", null, "Precise", occurredAt = at.plusNanos(123_456_789)))

        assertEquals(at.plusNanos(123_456_000), entry.occurredAt)
        assertEquals(listOf(entry), store.list(incident))
    }

    @Test
    fun `lists by occurrence time, then sequence, per incident`() {
        val incident = givenIncident()
        val late = store.append(incident, NewTimelineEntry("NOTE", null, "late", occurredAt = at.plusSeconds(60)))
        val early = store.append(incident, NewTimelineEntry("NOTE", null, "early", occurredAt = at))
        val sameAsEarly = store.append(incident, NewTimelineEntry("NOTE", null, "same", occurredAt = at))
        store.append(givenIncident(), NewTimelineEntry("NOTE", null, "elsewhere", occurredAt = at))

        assertEquals(listOf(early, sameAsEarly, late), store.list(incident))
        assertEquals(emptyList<TimelineEntry>(), store.list(UUID.randomUUID()))
    }
}
