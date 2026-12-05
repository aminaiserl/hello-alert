package com.amina.helloAlert.alerts.application

import com.amina.helloAlert.alerts.domain.Alert
import com.amina.helloAlert.alerts.domain.AlertEvent
import com.amina.helloAlert.alerts.domain.AlertStatus
import com.amina.helloAlert.alerts.domain.RoutingStep
import java.time.Instant
import java.util.UUID

/**
 * Which alerts to return. An alert is visible if [teamIds] is null (the administrator), contains its team,
 * or it was reported by [orReportedBy]. The other fields narrow the result further.
 */
data class AlertFilter(
    val teamIds: Set<UUID>?,
    val orReportedBy: UUID? = null,
    val teamId: UUID? = null,
    val status: AlertStatus? = null,
    val severity: Int? = null,
    val reportedBy: UUID? = null,
)

/** Persistence port for alerts and their history. */
interface AlertStore {
    fun insert(alert: Alert)

    fun get(alertId: UUID): Alert?

    /** The alerts among [alertIds] (unknown ids are skipped), oldest first. */
    fun findAll(alertIds: Collection<UUID>): List<Alert>

    /** Replaces the alert if its stored status is still [expected] (guards concurrent transitions). */
    fun update(
        alert: Alert,
        expected: AlertStatus,
    ): Boolean

    /** Matching alerts, newest first. */
    fun search(
        filter: AlertFilter,
        limit: Int,
    ): List<Alert>

    fun appendEvent(event: AlertEvent)

    /** The alert's history in the order it was recorded. */
    fun events(alertId: UUID): List<AlertEvent>
}

/** A pending escalation: at [dueAt], unless the alert was acknowledged, notify per [kind] (RETRY or OWNER). */
data class EscalationStep(
    val id: UUID,
    val alertId: UUID,
    val kind: RoutingStep,
    /** The responder to remind (RETRY); null for OWNER. */
    val targetUserId: UUID?,
    val dueAt: Instant,
    /** How many times running this step has failed so far. */
    val attempts: Int = 0,
)

/** Durable queue of escalation steps (a table in production, so pending steps survive restarts). */
interface EscalationQueue {
    fun schedule(step: EscalationStep)

    /** Removes the alert's pending steps; returns how many. */
    fun cancel(alertId: UUID): Int

    /** The alert's pending steps by due time. */
    fun pending(alertId: UUID): List<EscalationStep>

    /**
     * Claims the earliest step due at [now], or null if none. Run it in a transaction ([AlertTransactions]) and
     * [remove] the step in that same transaction: until it ends, other instances skip the step (`SKIP LOCKED`).
     * Steps given up on are never claimed.
     */
    fun claimNextDue(now: Instant): EscalationStep?

    fun remove(stepId: UUID)

    /**
     * Records a failed run of the step: it counts one more attempt and becomes due again at [retryAt], or, if
     * [retryAt] is null, is given up on (kept for diagnosis, but no longer pending or due).
     */
    fun recordFailure(
        stepId: UUID,
        retryAt: Instant?,
    )
}

/** Runs a block atomically (one database transaction in production). */
interface AlertTransactions {
    fun <T> run(block: () -> T): T
}
