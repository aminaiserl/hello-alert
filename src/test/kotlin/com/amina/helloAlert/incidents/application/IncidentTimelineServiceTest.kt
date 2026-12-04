package com.amina.helloAlert.incidents.application

import com.amina.helloAlert.incidents.application.events.IncidentTimelineChanged
import com.amina.helloAlert.incidents.infrastructure.DirectIncidentTransactions
import com.amina.helloAlert.incidents.infrastructure.InMemoryTimelineStore
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.time.Instant
import java.util.UUID

class IncidentTimelineServiceTest {
    private val incidentId = UUID.randomUUID()
    private val teamId = UUID.randomUUID()
    private val published = mutableListOf<Any>()
    private val timeline =
        IncidentTimelineService({
            if (it ==
                incidentId
            ) {
                teamId
            } else {
                null
            }
        }, InMemoryTimelineStore(), published::add, DirectIncidentTransactions())

    @Test
    fun `appends an entry and announces the change`() {
        val entry = timeline.append(incidentId, NewTimelineEntry("COPILOT_STEP_RAN", null, "Ran restart", occurredAt = Instant.EPOCH))

        assertEquals(listOf(entry), timeline.list(incidentId))
        assertEquals(listOf<Any>(IncidentTimelineChanged(incidentId, teamId, entry.id)), published)
    }

    @Test
    fun `rejects unknown incidents and invalid entries`() {
        assertThrows<IncidentNotFound> {
            timeline.append(
                UUID.randomUUID(),
                NewTimelineEntry("NOTE", null, "x", occurredAt = Instant.EPOCH),
            )
        }
        assertEquals(emptyList<TimelineEntry>(), timeline.list(UUID.randomUUID()))
        assertThrows<InvalidTimelineEntry> { timeline.append(incidentId, NewTimelineEntry(" ", null, "x", occurredAt = Instant.EPOCH)) }
        assertThrows<InvalidTimelineEntry> { timeline.append(incidentId, NewTimelineEntry("NOTE", null, " ", occurredAt = Instant.EPOCH)) }
        assertEquals(emptyList<Any>(), published)
    }
}
