package com.amina.helloAlert.incidents.application

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.Instant
import java.util.UUID
import java.util.concurrent.Callable
import java.util.concurrent.Executors

/** Shared behavioural contract for every [IncidentStore] implementation. */
abstract class IncidentStoreContract {
    protected abstract val store: IncidentStore

    protected abstract fun givenTeam(): UUID

    protected abstract fun givenUser(): UUID

    /** An alert id the store may link (incidents do not reference alert rows by foreign key). */
    protected open fun givenAlert(): UUID = UUID.randomUUID()

    private val at = Instant.parse("2026-12-04T10:00:00Z")

    private fun incident(
        teamId: UUID = givenTeam(),
        number: Long = 1,
        openedAt: Instant = at,
        status: IncidentStatus = IncidentStatus.OPEN,
    ): Incident {
        val user = givenUser()
        return Incident(UUID.randomUUID(), teamId, number, "Checkout down", status, 2, false, user, user, openedAt, openedAt)
    }

    @Test
    fun `numbers incidents per team from 1`() {
        val (team, other) = givenTeam() to givenTeam()

        assertEquals(listOf(1L, 2L, 3L), List(3) { store.nextNumber(team) })
        assertEquals(1L, store.nextNumber(other))
    }

    @Test
    fun `hands out distinct numbers under concurrency`() {
        val team = givenTeam()
        val pool = Executors.newFixedThreadPool(4)
        try {
            val numbers = pool.invokeAll(List(12) { Callable { store.nextNumber(team) } }).map { it.get() }

            assertEquals((1L..12L).toSet(), numbers.toSet())
        } finally {
            pool.shutdown()
        }
    }

    @Test
    fun `saves, reads and updates an incident while it has the expected status`() {
        val incident = incident()
        store.insert(incident)
        assertEquals(incident, store.get(incident.id))
        assertNull(store.get(UUID.randomUUID()))
        val commander = givenUser()
        val resolved =
            incident.copy(
                title = "Renamed",
                status = IncidentStatus.RESOLVED,
                severity = 1,
                severityOverridden = true,
                commanderId = commander,
                updatedAt = at.plusSeconds(60),
                resolvedAt = at.plusSeconds(60),
                closedAt = at.plusSeconds(90),
            )

        assertFalse(store.update(resolved, IncidentStatus.INVESTIGATING))
        assertTrue(store.update(resolved, IncidentStatus.OPEN))

        assertEquals(resolved, store.get(incident.id))
    }

    @Test
    fun `links each alert to at most one incident`() {
        val team = givenTeam()
        val incident = incident(team, 1).also(store::insert)
        val other = incident(team, 2).also(store::insert)
        val (first, second) = givenAlert() to givenAlert()

        assertTrue(store.link(incident.id, first, at))
        assertTrue(store.link(incident.id, second, at.plusSeconds(1)))
        assertFalse(store.link(other.id, first, at))
        assertFalse(store.link(incident.id, first, at))

        assertEquals(listOf(first, second), store.alertIds(incident.id))
        assertEquals(incident.id, store.incidentOf(first))
        assertTrue(store.unlink(incident.id, first))
        assertFalse(store.unlink(incident.id, first))
        assertNull(store.incidentOf(first))
        assertEquals(listOf(second), store.alertIds(incident.id))
        assertTrue(store.link(other.id, first, at))
    }

    @Test
    fun `searches visible incidents newest first`() {
        val (team, otherTeam) = givenTeam() to givenTeam()
        val old = incident(team, 1, at).also(store::insert)
        val newer = incident(team, 2, at.plusSeconds(60), IncidentStatus.INVESTIGATING).also(store::insert)
        val elsewhere = incident(otherTeam, 1, at.plusSeconds(30)).also(store::insert)
        val alert = givenAlert()
        store.link(old.id, alert, at)

        assertEquals(listOf(newer.id, old.id), store.search(IncidentFilter(setOf(team)), 10).map { it.id })
        assertEquals(listOf(newer.id), store.search(IncidentFilter(setOf(team, otherTeam)), 1).map { it.id })
        assertEquals(listOf(elsewhere.id), store.search(IncidentFilter(null, teamId = otherTeam), 10).map { it.id })
        assertEquals(listOf(newer.id), store.search(IncidentFilter(setOf(team), status = IncidentStatus.INVESTIGATING), 10).map { it.id })
        assertEquals(listOf(old.id), store.search(IncidentFilter(null, alertId = alert), 10).map { it.id })
        assertEquals(emptyList<Incident>(), store.search(IncidentFilter(emptySet()), 10))
    }
}
