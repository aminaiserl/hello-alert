package com.amina.helloAlert.incidents.application

import java.time.Instant
import java.util.UUID

/** Public incidents API: read an incident with its linked alerts. No authorization: callers authorize the actor. */
interface IncidentReader {
    fun get(incidentId: UUID): IncidentView?
}

data class IncidentView(
    val id: UUID,
    val teamId: UUID,
    val number: Long,
    val title: String,
    val status: IncidentStatus,
    val severity: Int,
    val commanderId: UUID?,
    val serviceIds: Set<UUID>,
    val alerts: List<LinkedAlert>,
    val openedAt: Instant,
    val resolvedAt: Instant?,
    val closedAt: Instant?,
)

data class LinkedAlert(
    val id: UUID,
    val title: String,
    val description: String,
    val serviceId: UUID,
    val severity: Int,
    val createdAt: Instant,
)

enum class IncidentStatus { OPEN, INVESTIGATING, RESOLVED, CLOSED }

/**
 * Public incidents API: the incident timeline. [append] publishes `IncidentTimelineChanged` after commit and
 * throws [IncidentNotFound] for an unknown incident. No authorization: callers authorize the actor.
 */
interface IncidentTimeline {
    fun append(
        incidentId: UUID,
        entry: NewTimelineEntry,
    ): TimelineEntry

    /** Ordered by occurredAt, then sequence. Empty for an unknown incident. */
    fun list(incidentId: UUID): List<TimelineEntry>
}

data class NewTimelineEntry(
    /** e.g. STATUS_CHANGED, NOTE, ALERT_LINKED, SEVERITY_CHANGED, COPILOT_STEP_RAN, POSTMORTEM_APPROVED. */
    val type: String,
    /** Null = system. */
    val actorId: UUID?,
    /** One human-readable line. */
    val summary: String,
    /** JSON-serializable. */
    val details: Map<String, Any?> = emptyMap(),
    val occurredAt: Instant,
)

data class TimelineEntry(
    val id: UUID,
    val incidentId: UUID,
    val sequence: Long,
    val type: String,
    val actorId: UUID?,
    val summary: String,
    val details: Map<String, Any?>,
    val occurredAt: Instant,
)
