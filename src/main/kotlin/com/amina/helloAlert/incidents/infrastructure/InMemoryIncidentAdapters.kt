package com.amina.helloAlert.incidents.infrastructure

import com.amina.helloAlert.incidents.application.Incident
import com.amina.helloAlert.incidents.application.IncidentFilter
import com.amina.helloAlert.incidents.application.IncidentStatus
import com.amina.helloAlert.incidents.application.IncidentStore
import com.amina.helloAlert.incidents.application.IncidentTransactions
import com.amina.helloAlert.incidents.application.NewTimelineEntry
import com.amina.helloAlert.incidents.application.TimelineEntry
import com.amina.helloAlert.incidents.application.TimelineStore
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.UUID

/** In-memory [IncidentStore] for fast unit tests. */
class InMemoryIncidentStore : IncidentStore {
    private data class Link(
        val incidentId: UUID,
        val alertId: UUID,
    )

    private val counters = mutableMapOf<UUID, Long>()
    private val incidents = linkedMapOf<UUID, Incident>()
    private val links = mutableListOf<Link>()

    override fun nextNumber(teamId: UUID): Long = synchronized(this) { counters.merge(teamId, 1L, Long::plus)!! }

    override fun insert(incident: Incident): Unit = synchronized(this) { incidents[incident.id] = incident }

    override fun get(incidentId: UUID): Incident? = synchronized(this) { incidents[incidentId] }

    override fun update(
        incident: Incident,
        expected: IncidentStatus,
    ): Boolean =
        synchronized(this) {
            if (incidents[incident.id]?.status != expected) return false
            incidents[incident.id] = incident
            true
        }

    override fun search(
        filter: IncidentFilter,
        limit: Int,
    ): List<Incident> =
        synchronized(this) {
            val withAlert = filter.alertId?.let { alertId -> links.filter { it.alertId == alertId }.map { it.incidentId }.toSet() }
            incidents.values
                .reversed()
                .filter { filter.teamIds == null || it.teamId in filter.teamIds }
                .filter { filter.teamId == null || it.teamId == filter.teamId }
                .filter { filter.status == null || it.status == filter.status }
                .filter { withAlert == null || it.id in withAlert }
                .sortedByDescending { it.openedAt }
                .take(limit)
        }

    override fun link(
        incidentId: UUID,
        alertId: UUID,
        at: Instant,
    ): Boolean =
        synchronized(this) {
            if (links.any { it.alertId == alertId }) return false
            links += Link(incidentId, alertId)
            true
        }

    override fun unlink(
        incidentId: UUID,
        alertId: UUID,
    ): Boolean = synchronized(this) { links.remove(Link(incidentId, alertId)) }

    override fun alertIds(incidentId: UUID): List<UUID> =
        synchronized(this) { links.filter { it.incidentId == incidentId }.map { it.alertId } }

    override fun incidentOf(alertId: UUID): UUID? = synchronized(this) { links.firstOrNull { it.alertId == alertId }?.incidentId }
}

/** In-memory [TimelineStore] for fast unit tests. */
class InMemoryTimelineStore : TimelineStore {
    private val entries = mutableListOf<TimelineEntry>()
    private var sequence = 0L

    override fun append(
        incidentId: UUID,
        entry: NewTimelineEntry,
    ): TimelineEntry =
        synchronized(this) {
            TimelineEntry(
                UUID.randomUUID(),
                incidentId,
                ++sequence,
                entry.type,
                entry.actorId,
                entry.summary,
                entry.details,
                // Same precision as PostgreSQL, so both stores behave alike.
                entry.occurredAt.truncatedTo(ChronoUnit.MICROS),
            ).also { entries += it }
        }

    override fun list(incidentId: UUID): List<TimelineEntry> =
        synchronized(this) { entries.filter { it.incidentId == incidentId }.sortedWith(compareBy({ it.occurredAt }, { it.sequence })) }
}

/** Runs blocks directly; for in-memory adapters, which have no rollback. */
class DirectIncidentTransactions : IncidentTransactions {
    override fun <T> run(block: () -> T): T = block()
}
