package com.amina.helloAlert.incidents.application

import java.time.Instant
import java.util.UUID

/** An incident record. The severity follows the most severe linked alert until [severityOverridden]. */
data class Incident(
    val id: UUID,
    val teamId: UUID,
    /** Team-scoped number, shown as `INC-<number>`. */
    val number: Long,
    val title: String,
    val status: IncidentStatus,
    val severity: Int,
    val severityOverridden: Boolean,
    val commanderId: UUID?,
    val createdBy: UUID,
    val openedAt: Instant,
    val updatedAt: Instant,
    val resolvedAt: Instant? = null,
    val closedAt: Instant? = null,
) {
    val label: String get() = "INC-$number"
}

/** Which incidents to return: of [teamIds] (null = every team), narrowed by the other fields. */
data class IncidentFilter(
    val teamIds: Set<UUID>?,
    val teamId: UUID? = null,
    val status: IncidentStatus? = null,
    val alertId: UUID? = null,
)

/** Persistence port for incidents and their alert links. */
interface IncidentStore {
    /** The next team-scoped incident number (1, 2, …); safe under concurrency. */
    fun nextNumber(teamId: UUID): Long

    fun insert(incident: Incident)

    fun get(incidentId: UUID): Incident?

    /** Replaces the incident if its stored status is still [expected]. */
    fun update(
        incident: Incident,
        expected: IncidentStatus,
    ): Boolean

    /** Matching incidents, newest first. */
    fun search(
        filter: IncidentFilter,
        limit: Int,
    ): List<Incident>

    /** Links the alert; false if it is already linked to an incident (an alert belongs to at most one). */
    fun link(
        incidentId: UUID,
        alertId: UUID,
        at: Instant,
    ): Boolean

    fun unlink(
        incidentId: UUID,
        alertId: UUID,
    ): Boolean

    /** Linked alert ids in link order. */
    fun alertIds(incidentId: UUID): List<UUID>

    fun incidentOf(alertId: UUID): UUID?
}

/** Persistence port for timeline entries (same semantics as [IncidentTimeline], without checks or events). */
interface TimelineStore {
    fun append(
        incidentId: UUID,
        entry: NewTimelineEntry,
    ): TimelineEntry

    fun list(incidentId: UUID): List<TimelineEntry>
}

/** Runs a block atomically (one database transaction in production). */
interface IncidentTransactions {
    fun <T> run(block: () -> T): T
}

/** Publishes the module's events (Spring application events in production). Call inside a transaction. */
fun interface IncidentEventPublisher {
    fun publish(event: Any)
}
