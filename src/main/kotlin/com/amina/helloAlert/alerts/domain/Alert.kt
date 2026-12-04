package com.amina.helloAlert.alerts.domain

import java.time.Instant
import java.util.UUID

enum class AlertStatus { CREATED, ACKNOWLEDGED, RESOLVED, CLOSED }

/** How far routing got: the on-call responder was notified, the owner was escalated to, or nobody was on call. */
enum class RoutingState { ROUTED, ESCALATED, NEEDS_ATTENTION }

/** Who a routing notification went to: the on-call responder, the same responder again, the team owner, or every member. */
enum class RoutingStep { RESPONDER, RETRY, OWNER, ALL_MEMBERS }

/**
 * A reported alert. The team, team name and service name are captured when it is reported, so the alert
 * keeps them after the service is reassigned or archived. Severity: 1 Critical, 2 High, 3 Moderate.
 */
data class Alert(
    val id: UUID,
    val teamId: UUID,
    val teamName: String,
    val serviceId: UUID,
    val serviceName: String,
    val title: String,
    val description: String,
    val severity: Int,
    val status: AlertStatus,
    val routingState: RoutingState,
    val reporterId: UUID,
    val createdAt: Instant,
    val updatedAt: Instant,
    val acknowledgedAt: Instant? = null,
    val acknowledgedBy: UUID? = null,
    val resolvedAt: Instant? = null,
    val resolvedBy: UUID? = null,
    val closedAt: Instant? = null,
    val closedBy: UUID? = null,
)

enum class AlertEventType { CREATED, NOTIFIED, ACKNOWLEDGED, RESOLVED, CLOSED, SEVERITY_CHANGED }

/**
 * One entry of an alert's routing and audit history. [actorId] is null for system actions (routing).
 * NOTIFIED events carry [step] and [recipientIds]; SEVERITY_CHANGED events carry the severities and the reason in [note].
 */
data class AlertEvent(
    val id: UUID,
    val alertId: UUID,
    val type: AlertEventType,
    val actorId: UUID?,
    val occurredAt: Instant,
    val step: RoutingStep? = null,
    val recipientIds: List<UUID> = emptyList(),
    val fromSeverity: Int? = null,
    val toSeverity: Int? = null,
    val note: String? = null,
)

/** Lifecycle and validation rules. The problem functions return an error message, or null when valid. */
object AlertRules {
    const val MAX_TITLE_LENGTH = 200
    const val MAX_DESCRIPTION_LENGTH = 10_000
    const val MAX_REASON_LENGTH = 1000
    val SEVERITIES = 1..3

    private val NEXT =
        mapOf(
            AlertStatus.CREATED to AlertStatus.ACKNOWLEDGED,
            AlertStatus.ACKNOWLEDGED to AlertStatus.RESOLVED,
            AlertStatus.RESOLVED to AlertStatus.CLOSED,
        )

    fun canMove(
        from: AlertStatus,
        to: AlertStatus,
    ): Boolean = NEXT[from] == to

    fun titleProblem(title: String): String? =
        when {
            title.isEmpty() -> "A title is required"
            title.length > MAX_TITLE_LENGTH -> "A title has at most $MAX_TITLE_LENGTH characters"
            else -> null
        }

    fun descriptionProblem(description: String): String? =
        if (description.length > MAX_DESCRIPTION_LENGTH) "A description has at most $MAX_DESCRIPTION_LENGTH characters" else null

    fun severityProblem(severity: Int): String? =
        if (severity in
            SEVERITIES
        ) {
            null
        } else {
            "Severity must be 1 (Critical), 2 (High) or 3 (Moderate)"
        }

    fun reasonProblem(reason: String): String? =
        when {
            reason.isBlank() -> "A reason is required"
            reason.length > MAX_REASON_LENGTH -> "A reason has at most $MAX_REASON_LENGTH characters"
            else -> null
        }
}
