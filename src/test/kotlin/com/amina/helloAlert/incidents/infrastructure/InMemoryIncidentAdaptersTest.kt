package com.amina.helloAlert.incidents.infrastructure

import com.amina.helloAlert.incidents.application.IncidentStoreContract
import com.amina.helloAlert.incidents.application.NewTimelineEntry
import com.amina.helloAlert.incidents.application.TimelineStoreContract
import com.amina.helloAlert.incidents.application.events.IncidentTimelineChanged
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import java.time.Instant
import java.util.UUID

class InMemoryIncidentStoreTest : IncidentStoreContract() {
    override val store = InMemoryIncidentStore()

    override fun givenTeam(): UUID = UUID.randomUUID()

    override fun givenUser(): UUID = UUID.randomUUID()
}

class InMemoryTimelineStoreTest : TimelineStoreContract() {
    override val store = InMemoryTimelineStore()

    override fun givenIncident(): UUID = UUID.randomUUID()

    override fun givenUser(): UUID = UUID.randomUUID()
}

class InMemoryIncidentsTest {
    @Test
    fun `serves seeded incidents and records timeline events for other modules' tests`() {
        val incidents = InMemoryIncidents()
        val team = UUID.randomUUID()
        val seeded = incidents.add(team, title = "Ledger drift")

        val entry = incidents.append(seeded.id, NewTimelineEntry("COPILOT_STEP_RAN", null, "Ran it", occurredAt = Instant.EPOCH))

        assertEquals(seeded, incidents.get(seeded.id))
        assertEquals("Ledger drift", seeded.alerts.single().title)
        assertEquals(listOf(entry), incidents.list(seeded.id))
        assertEquals(listOf<Any>(IncidentTimelineChanged(seeded.id, team, entry.id)), incidents.events)
    }
}
