package com.amina.helloAlert.alerts.infrastructure

import com.amina.helloAlert.alerts.application.AlertFilter
import com.amina.helloAlert.alerts.application.AlertStore
import com.amina.helloAlert.alerts.application.AlertTransactions
import com.amina.helloAlert.alerts.application.EscalationQueue
import com.amina.helloAlert.alerts.application.EscalationStep
import com.amina.helloAlert.alerts.domain.Alert
import com.amina.helloAlert.alerts.domain.AlertEvent
import com.amina.helloAlert.alerts.domain.AlertStatus
import java.time.Instant
import java.util.UUID

/** In-memory [AlertStore] for fast unit tests in any module. */
class InMemoryAlertStore : AlertStore {
    private val alerts = linkedMapOf<UUID, Alert>()
    private val events = mutableListOf<AlertEvent>()

    override fun insert(alert: Alert): Unit = synchronized(this) { alerts[alert.id] = alert }

    override fun get(alertId: UUID): Alert? = synchronized(this) { alerts[alertId] }

    override fun findAll(alertIds: Collection<UUID>): List<Alert> =
        synchronized(this) { alerts.values.filter { it.id in alertIds }.sortedBy { it.createdAt } }

    override fun update(
        alert: Alert,
        expected: AlertStatus,
    ): Boolean =
        synchronized(this) {
            if (alerts[alert.id]?.status != expected) return false
            alerts[alert.id] = alert
            true
        }

    override fun search(
        filter: AlertFilter,
        limit: Int,
    ): List<Alert> =
        synchronized(this) {
            alerts.values
                .reversed()
                .filter { filter.teamIds == null || it.teamId in filter.teamIds || it.reporterId == filter.orReportedBy }
                .filter { filter.teamId == null || it.teamId == filter.teamId }
                .filter { filter.status == null || it.status == filter.status }
                .filter { filter.severity == null || it.severity == filter.severity }
                .filter { filter.reportedBy == null || it.reporterId == filter.reportedBy }
                .sortedByDescending { it.createdAt }
                .take(limit)
        }

    override fun appendEvent(event: AlertEvent): Unit = synchronized(this) { events += event }

    override fun events(alertId: UUID): List<AlertEvent> = synchronized(this) { events.filter { it.alertId == alertId } }
}

/** In-memory [EscalationQueue] for fast unit tests. */
class InMemoryEscalationQueue : EscalationQueue {
    private val steps = mutableListOf<EscalationStep>()
    private val failed = mutableSetOf<UUID>()

    override fun schedule(step: EscalationStep): Unit = synchronized(this) { steps += step }

    override fun cancel(alertId: UUID): Int =
        synchronized(this) {
            val before = steps.size
            steps.filter { it.alertId == alertId }.forEach { failed -= it.id }
            steps.removeIf { it.alertId == alertId }
            before - steps.size
        }

    override fun pending(alertId: UUID): List<EscalationStep> =
        synchronized(this) {
            steps.filter { it.alertId == alertId && it.id !in failed }.sortedBy { it.dueAt }
        }

    override fun claimNextDue(now: Instant): EscalationStep? =
        synchronized(this) {
            steps.filter { it.id !in failed && !it.dueAt.isAfter(now) }.minByOrNull { it.dueAt }
        }

    override fun remove(stepId: UUID): Unit = synchronized(this) { steps.removeIf { it.id == stepId } }

    override fun recordFailure(
        stepId: UUID,
        retryAt: Instant?,
    ): Unit =
        synchronized(this) {
            val index = steps.indexOfFirst { it.id == stepId }
            if (index < 0) return
            val step = steps[index]
            steps[index] = step.copy(attempts = step.attempts + 1, dueAt = retryAt ?: step.dueAt)
            if (retryAt == null) failed += stepId
        }
}

/** Runs blocks directly; for in-memory adapters, which have no rollback. */
class DirectAlertTransactions : AlertTransactions {
    override fun <T> run(block: () -> T): T = block()
}
