package com.amina.helloAlert.alerts.application

import com.amina.helloAlert.alerts.domain.Alert
import com.amina.helloAlert.alerts.domain.AlertEvent
import com.amina.helloAlert.alerts.domain.AlertEventType
import com.amina.helloAlert.alerts.domain.AlertRules
import com.amina.helloAlert.alerts.domain.AlertStatus
import com.amina.helloAlert.alerts.domain.RoutingState
import com.amina.helloAlert.alerts.domain.RoutingStep
import com.amina.helloAlert.identity.application.Actor
import com.amina.helloAlert.identity.application.TeamAccess
import com.amina.helloAlert.identity.application.TeamAuthorization
import com.amina.helloAlert.identity.application.UserDirectory
import com.amina.helloAlert.notifications.application.NewNotification
import com.amina.helloAlert.notifications.application.Notifier
import com.amina.helloAlert.oncall.application.OnCallDirectory
import com.amina.helloAlert.servicecatalog.application.ServiceDirectory
import com.amina.helloAlert.shared.api.Conflict
import com.amina.helloAlert.shared.api.NotFound
import com.amina.helloAlert.shared.api.ValidationFailed
import org.slf4j.LoggerFactory
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.util.UUID

data class AlertDraft(
    val title: String,
    val description: String,
    val serviceId: UUID,
    val severity: Int,
)

/** List filters; [mine] keeps only alerts the caller reported. */
data class AlertQuery(
    val teamId: UUID? = null,
    val status: AlertStatus? = null,
    val severity: Int? = null,
    val mine: Boolean = false,
)

data class AlertDetails(
    val alert: Alert,
    /** Routing and audit history, oldest first. */
    val events: List<AlertEvent>,
    /** When the next escalation step is due, or null if none is pending. */
    val nextEscalationAt: Instant?,
    /** Full names of the active users mentioned by the alert and its events. */
    val people: Map<UUID, String>,
)

/**
 * Alert use cases: reporting (any authenticated user), routing and escalation, and the lifecycle handled by
 * members of the alert's team (or the administrator). Reporters can read the alerts they reported.
 * Also the module's [AlertDirectory].
 */
class Alerting(
    private val store: AlertStore,
    private val queue: EscalationQueue,
    private val services: ServiceDirectory,
    private val onCall: OnCallDirectory,
    private val teamAccess: TeamAccess,
    private val users: UserDirectory,
    private val notifier: Notifier,
    private val authorization: TeamAuthorization,
    private val transactions: AlertTransactions,
    private val clock: Clock,
) : AlertDirectory {
    private val log = LoggerFactory.getLogger(javaClass)

    fun create(
        actor: Actor,
        draft: AlertDraft,
    ): Alert {
        val title = draft.title.trim()
        val description = draft.description.trim()
        val problem =
            AlertRules.titleProblem(title)
                ?: AlertRules.descriptionProblem(description)
                ?: AlertRules.severityProblem(draft.severity)
        if (problem != null) throw InvalidAlert(problem)
        val service = services.find(draft.serviceId) ?: throw InvalidAlert("The service does not exist or was archived")
        val now = clock.instant()
        val alert =
            Alert(
                id = UUID.randomUUID(),
                teamId = service.teamId,
                teamName = service.teamName,
                serviceId = service.id,
                serviceName = service.name,
                title = title,
                description = description,
                severity = draft.severity,
                status = AlertStatus.CREATED,
                routingState = RoutingState.ROUTED,
                reporterId = actor.userId,
                createdAt = now,
                updatedAt = now,
            )
        val routed =
            transactions.run {
                store.insert(alert)
                record(alert.id, AlertEventType.CREATED, actor.userId, now)
                route(alert, now)
            }
        log.info("Alert {} reported for team {} ({})", routed.id, routed.teamId, routed.routingState)
        return routed
    }

    fun list(
        actor: Actor,
        query: AlertQuery,
    ): List<Alert> {
        val visible =
            if (actor.isAdmin) {
                AlertFilter(teamIds = null)
            } else {
                AlertFilter(teamIds = teamAccess.teamsOf(actor.userId).map { it.teamId }.toSet(), orReportedBy = actor.userId)
            }
        val filter =
            visible.copy(
                teamId = query.teamId,
                status = query.status,
                severity = query.severity,
                reportedBy = actor.userId.takeIf { query.mine },
            )
        return store.search(filter, LIST_LIMIT)
    }

    /** The alert with its history. Visible to team members, the administrator and the reporter. */
    fun get(
        actor: Actor,
        alertId: UUID,
    ): AlertDetails {
        val alert = store.get(alertId) ?: throw AlertNotFound()
        if (alert.reporterId != actor.userId) authorization.requireMember(actor, alert.teamId)
        val events = store.events(alertId)
        val mentioned =
            listOfNotNull(alert.reporterId, alert.acknowledgedBy, alert.resolvedBy, alert.closedBy) +
                events.flatMap { listOfNotNull(it.actorId) + it.recipientIds }
        val people = users.findAll(mentioned.toSet()).associate { it.id to it.fullName }
        return AlertDetails(alert, events, queue.pending(alertId).minOfOrNull { it.dueAt }, people)
    }

    /** Acknowledging stops escalation. */
    fun acknowledge(
        actor: Actor,
        alertId: UUID,
    ): Alert =
        transition(actor, alertId, AlertStatus.ACKNOWLEDGED, AlertEventType.ACKNOWLEDGED) { alert, at ->
            alert.copy(acknowledgedAt = at, acknowledgedBy = actor.userId)
        }

    fun resolve(
        actor: Actor,
        alertId: UUID,
    ): Alert =
        transition(actor, alertId, AlertStatus.RESOLVED, AlertEventType.RESOLVED) { alert, at ->
            alert.copy(resolvedAt = at, resolvedBy = actor.userId)
        }

    fun close(
        actor: Actor,
        alertId: UUID,
    ): Alert =
        transition(actor, alertId, AlertStatus.CLOSED, AlertEventType.CLOSED) { alert, at ->
            alert.copy(closedAt = at, closedBy = actor.userId)
        }

    fun changeSeverity(
        actor: Actor,
        alertId: UUID,
        severity: Int,
        reason: String,
    ): Alert {
        val alert = store.get(alertId) ?: throw AlertNotFound()
        authorization.requireMember(actor, alert.teamId)
        val trimmed = reason.trim()
        val problem =
            AlertRules.severityProblem(severity)
                ?: AlertRules.reasonProblem(trimmed)
                ?: "The alert already has this severity".takeIf { severity == alert.severity }
        if (problem != null) throw InvalidSeverityChange(problem)
        if (alert.status == AlertStatus.CLOSED) throw AlertClosed()
        val now = clock.instant()
        val changed = alert.copy(severity = severity, updatedAt = now)
        transactions.run {
            if (!store.update(changed, alert.status)) throw ConcurrentAlertChange()
            store.appendEvent(
                AlertEvent(
                    UUID.randomUUID(),
                    alertId,
                    AlertEventType.SEVERITY_CHANGED,
                    actor.userId,
                    now,
                    fromSeverity = alert.severity,
                    toSeverity = severity,
                    note = trimmed,
                ),
            )
        }
        return changed
    }

    /**
     * Runs the escalation steps that are due now, each in its own transaction, so a failing step does not block
     * the others; called by the scheduled poller. A failed step is retried after 1, 2, 4 and 8 minutes and given
     * up on after [MAX_ESCALATION_ATTEMPTS] failures. Returns how many steps ran.
     */
    fun processDueEscalations(): Int {
        val now = clock.instant()
        var ran = 0
        repeat(ESCALATION_BATCH) {
            var claimed: EscalationStep? = null
            try {
                transactions.run {
                    claimed = queue.claimNextDue(now)
                    claimed?.let {
                        escalate(it, now)
                        queue.remove(it.id)
                    }
                }
            } catch (exception: RuntimeException) {
                val step = claimed ?: throw exception
                recordEscalationFailure(step, now, exception)
                return@repeat
            }
            if (claimed == null) return ran
            ran++
        }
        return ran
    }

    private fun recordEscalationFailure(
        step: EscalationStep,
        now: Instant,
        exception: RuntimeException,
    ) {
        val attempts = step.attempts + 1
        val retryAt = now.plus(ESCALATION_RETRY_DELAY.multipliedBy(1L shl step.attempts)).takeIf { attempts < MAX_ESCALATION_ATTEMPTS }
        transactions.run { queue.recordFailure(step.id, retryAt) }
        // Ids only: the exception message is not logged because it may carry alert text.
        if (retryAt == null) {
            log.error(
                "Escalation step {} of alert {} failed {} times ({}); giving up",
                step.id,
                step.alertId,
                attempts,
                exception.javaClass.name,
            )
        } else {
            log.warn("Escalation step {} of alert {} failed ({}); retrying at {}", step.id, step.alertId, exception.javaClass.name, retryAt)
        }
    }

    override fun find(alertId: UUID): Alert? = store.get(alertId)

    override fun findAll(alertIds: Collection<UUID>): List<Alert> = store.findAll(alertIds)

    override fun closeForIncident(
        alertIds: Collection<UUID>,
        actorId: UUID,
        note: String,
    ): List<Alert> {
        val now = clock.instant()
        return transactions.run {
            store.findAll(alertIds).filter { it.status != AlertStatus.CLOSED }.map { alert ->
                val closed = alert.copy(status = AlertStatus.CLOSED, closedAt = now, closedBy = actorId, updatedAt = now)
                if (!store.update(closed, alert.status)) throw ConcurrentAlertChange()
                queue.cancel(alert.id)
                store.appendEvent(AlertEvent(UUID.randomUUID(), alert.id, AlertEventType.CLOSED, actorId, now, note = note))
                closed
            }
        }
    }

    private fun transition(
        actor: Actor,
        alertId: UUID,
        target: AlertStatus,
        eventType: AlertEventType,
        stamp: (Alert, Instant) -> Alert,
    ): Alert {
        val alert = store.get(alertId) ?: throw AlertNotFound()
        authorization.requireMember(actor, alert.teamId)
        if (!AlertRules.canMove(alert.status, target)) throw IllegalAlertTransition(alert.status, target)
        val now = clock.instant()
        val changed = stamp(alert.copy(status = target, updatedAt = now), now)
        transactions.run {
            if (!store.update(changed, alert.status)) throw IllegalAlertTransition(alert.status, target)
            if (target == AlertStatus.ACKNOWLEDGED) queue.cancel(alertId)
            record(alertId, eventType, actor.userId, now)
        }
        log.info("Alert {} moved from {} to {}", alertId, alert.status, target)
        return changed
    }

    private fun route(
        alert: Alert,
        now: Instant,
    ): Alert {
        val responder = onCall.currentResponder(alert.teamId, now)
        if (responder == null) {
            val members = teamAccess.membersOf(alert.teamId).map { it.userId }
            notify(alert, RoutingStep.ALL_MEMBERS, members, now)
            val unrouted = alert.copy(routingState = RoutingState.NEEDS_ATTENTION)
            store.update(unrouted, alert.status)
            return unrouted
        }
        notify(alert, RoutingStep.RESPONDER, listOf(responder.userId), now)
        queue.schedule(
            EscalationStep(
                UUID.randomUUID(),
                alert.id,
                RoutingStep.RETRY,
                responder.userId,
                now.plus(onCall.settings(alert.teamId).ackTimeout),
            ),
        )
        return alert
    }

    private fun escalate(
        step: EscalationStep,
        now: Instant,
    ) {
        val alert = store.get(step.alertId)?.takeIf { it.status == AlertStatus.CREATED } ?: return
        when (step.kind) {
            RoutingStep.RETRY -> {
                notify(alert, RoutingStep.RETRY, listOfNotNull(step.targetUserId), now)
                queue.schedule(
                    EscalationStep(
                        UUID.randomUUID(),
                        alert.id,
                        RoutingStep.OWNER,
                        null,
                        now.plus(onCall.settings(alert.teamId).ackTimeout),
                    ),
                )
            }
            else -> {
                notify(alert, RoutingStep.OWNER, listOfNotNull(teamAccess.ownerOf(alert.teamId)?.userId), now)
                store.update(alert.copy(routingState = RoutingState.ESCALATED, updatedAt = now), AlertStatus.CREATED)
            }
        }
        log.info("Alert {} escalation step {} ran", alert.id, step.kind)
    }

    private fun notify(
        alert: Alert,
        step: RoutingStep,
        recipients: List<UUID>,
        now: Instant,
    ) {
        val label = "SEV${alert.severity} ${alert.serviceName}: ${alert.title}"
        val (type, title) =
            when (step) {
                RoutingStep.RESPONDER -> "ALERT_ASSIGNED" to label
                RoutingStep.RETRY -> "ALERT_REMINDER" to "Reminder: $label"
                RoutingStep.OWNER -> "ALERT_ESCALATED" to "Escalated: $label"
                RoutingStep.ALL_MEMBERS -> "ALERT_UNROUTED" to "Nobody on call: $label"
            }
        notifier.notify(recipients, NewNotification(type, title, alert.id))
        store.appendEvent(
            AlertEvent(UUID.randomUUID(), alert.id, AlertEventType.NOTIFIED, null, now, step = step, recipientIds = recipients),
        )
    }

    private fun record(
        alertId: UUID,
        type: AlertEventType,
        actorId: UUID?,
        at: Instant,
    ) = store.appendEvent(AlertEvent(UUID.randomUUID(), alertId, type, actorId, at))

    private companion object {
        const val LIST_LIMIT = 200
        const val ESCALATION_BATCH = 50
        const val MAX_ESCALATION_ATTEMPTS = 5
        val ESCALATION_RETRY_DELAY: Duration = Duration.ofMinutes(1)
    }
}

class InvalidAlert(
    message: String,
) : ValidationFailed("INVALID_ALERT", message)

class InvalidSeverityChange(
    message: String,
) : ValidationFailed("INVALID_SEVERITY_CHANGE", message)

class AlertNotFound : NotFound("ALERT_NOT_FOUND", "No such alert was found")

class IllegalAlertTransition(
    from: AlertStatus,
    to: AlertStatus,
) : Conflict("ILLEGAL_ALERT_TRANSITION", "An alert cannot move from $from to $to")

class AlertClosed : Conflict("ALERT_CLOSED", "The alert is closed")

class ConcurrentAlertChange : Conflict("ALERT_CHANGED", "The alert was changed at the same time; reload and try again")
