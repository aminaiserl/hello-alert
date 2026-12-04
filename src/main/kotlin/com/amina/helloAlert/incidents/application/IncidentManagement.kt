package com.amina.helloAlert.incidents.application

import com.amina.helloAlert.alerts.application.AlertDirectory
import com.amina.helloAlert.alerts.domain.Alert
import com.amina.helloAlert.alerts.domain.AlertStatus
import com.amina.helloAlert.identity.application.Actor
import com.amina.helloAlert.identity.application.TeamAccess
import com.amina.helloAlert.identity.application.TeamAuthorization
import com.amina.helloAlert.identity.application.UserDirectory
import com.amina.helloAlert.incidents.application.events.IncidentStatusChanged
import com.amina.helloAlert.shared.api.Conflict
import com.amina.helloAlert.shared.api.NotFound
import com.amina.helloAlert.shared.api.ValidationFailed
import org.slf4j.LoggerFactory
import java.time.Clock
import java.time.Instant
import java.util.UUID

data class IncidentDraft(
    val alertIds: List<UUID>,
    /** Defaults to the title of the first alert. */
    val title: String?,
)

data class IncidentQuery(
    val teamId: UUID? = null,
    val status: IncidentStatus? = null,
    val alertId: UUID? = null,
)

data class IncidentDetails(
    val incident: Incident,
    /** Linked alerts in link order. */
    val alerts: List<Alert>,
    /** Full names of active users mentioned by the incident (commander, creator). */
    val people: Map<UUID, String>,
)

/**
 * Incident use cases for members of the incident's team (and the administrator): open from alerts, link and
 * unlink alerts, move through the lifecycle, change severity and commander, and add notes. Every change is
 * written to the timeline. Also the module's [IncidentReader].
 */
class IncidentManagement(
    private val store: IncidentStore,
    private val timeline: IncidentTimeline,
    private val alerts: AlertDirectory,
    private val teamAccess: TeamAccess,
    private val users: UserDirectory,
    private val authorization: TeamAuthorization,
    private val transactions: IncidentTransactions,
    private val events: IncidentEventPublisher,
    private val clock: Clock,
) : IncidentReader {
    private val log = LoggerFactory.getLogger(javaClass)

    override fun get(incidentId: UUID): IncidentView? {
        val incident = store.get(incidentId) ?: return null
        val linked = linkedAlerts(incident.id)
        return IncidentView(
            id = incident.id,
            teamId = incident.teamId,
            number = incident.number,
            title = incident.title,
            status = incident.status,
            severity = incident.severity,
            commanderId = incident.commanderId,
            serviceIds = linked.map { it.serviceId }.toSet(),
            alerts = linked.map { LinkedAlert(it.id, it.title, it.description, it.serviceId, it.severity, it.createdAt) },
            openedAt = incident.openedAt,
            resolvedAt = incident.resolvedAt,
            closedAt = incident.closedAt,
        )
    }

    fun create(
        actor: Actor,
        draft: IncidentDraft,
    ): Incident {
        val alertIds = draft.alertIds.distinct()
        if (alertIds.isEmpty()) throw InvalidIncident("Pick at least one alert")
        val found = alerts.findAll(alertIds).associateBy { it.id }
        val linked = alertIds.map { found[it] ?: throw InvalidIncident("An alert does not exist") }
        val teamId = linked.first().teamId
        if (linked.any { it.teamId != teamId }) throw InvalidIncident("All alerts must belong to the same team")
        authorization.requireMember(actor, teamId)
        linked.forEach(::requireLinkable)
        val title = (draft.title?.trim()?.takeIf(String::isNotEmpty) ?: linked.first().title)
        if (title.length > MAX_TITLE_LENGTH) throw InvalidIncident("A title has at most $MAX_TITLE_LENGTH characters")
        val now = clock.instant()
        val incident =
            transactions.run {
                val created =
                    Incident(
                        id = UUID.randomUUID(),
                        teamId = teamId,
                        number = store.nextNumber(teamId),
                        title = title,
                        status = IncidentStatus.OPEN,
                        severity = linked.minOf { it.severity },
                        severityOverridden = false,
                        commanderId = actor.userId,
                        createdBy = actor.userId,
                        openedAt = now,
                        updatedAt = now,
                    )
                store.insert(created)
                append(created, "INCIDENT_OPENED", actor, "${created.label} opened", mapOf("number" to created.number), now)
                linked.forEach { alert ->
                    if (!store.link(created.id, alert.id, now)) throw AlertAlreadyLinked()
                    append(created, "ALERT_LINKED", actor, "Alert linked: ${alert.title}", alertDetails(alert), now)
                }
                created
            }
        log.info("Incident {} opened for team {} with {} alerts", incident.id, teamId, linked.size)
        return incident
    }

    fun list(
        actor: Actor,
        query: IncidentQuery,
    ): List<Incident> {
        val teamIds = if (actor.isAdmin) null else teamAccess.teamsOf(actor.userId).map { it.teamId }.toSet()
        return store.search(IncidentFilter(teamIds, query.teamId, query.status, query.alertId), LIST_LIMIT)
    }

    fun details(
        actor: Actor,
        incidentId: UUID,
    ): IncidentDetails {
        val incident = authorized(actor, incidentId)
        val people = users.findAll(listOfNotNull(incident.commanderId, incident.createdBy).toSet()).associate { it.id to it.fullName }
        return IncidentDetails(incident, linkedAlerts(incidentId), people)
    }

    fun timeline(
        actor: Actor,
        incidentId: UUID,
    ): List<TimelineEntry> {
        authorized(actor, incidentId)
        return timeline.list(incidentId)
    }

    /** Closing closes every linked alert that is still open and records each one on the timeline. */
    fun changeStatus(
        actor: Actor,
        incidentId: UUID,
        target: IncidentStatus,
    ): Incident {
        val incident = authorized(actor, incidentId)
        if (!IncidentRules.canMove(incident.status, target)) throw IllegalIncidentTransition(incident.status, target)
        val now = clock.instant()
        val changed =
            incident.copy(
                status = target,
                updatedAt = now,
                resolvedAt = if (target == IncidentStatus.RESOLVED) now else incident.resolvedAt.takeIf { target == IncidentStatus.CLOSED },
                closedAt = if (target == IncidentStatus.CLOSED) now else null,
            )
        transactions.run {
            if (!store.update(changed, incident.status)) throw IllegalIncidentTransition(incident.status, target)
            append(
                changed,
                "STATUS_CHANGED",
                actor,
                "Status changed from ${incident.status.label()} to ${target.label()}",
                mapOf("from" to incident.status.name, "to" to target.name),
                now,
            )
            if (target == IncidentStatus.CLOSED) {
                alerts.closeForIncident(store.alertIds(incidentId), actor.userId, "Closed with ${incident.label}").forEach {
                    append(changed, "ALERT_CLOSED", actor, "Alert closed: ${it.title}", mapOf("alertId" to it.id.toString()), now)
                }
            }
            events.publish(IncidentStatusChanged(incidentId, incident.teamId, incident.status, target))
        }
        log.info("Incident {} moved from {} to {}", incidentId, incident.status, target)
        return changed
    }

    fun linkAlert(
        actor: Actor,
        incidentId: UUID,
        alertId: UUID,
    ): Incident {
        val incident = open(actor, incidentId)
        val alert = alerts.find(alertId) ?: throw InvalidIncident("The alert does not exist")
        if (alert.teamId != incident.teamId) throw InvalidIncident("The alert belongs to another team")
        requireLinkable(alert)
        val now = clock.instant()
        return transactions.run {
            if (!store.link(incidentId, alertId, now)) throw AlertAlreadyLinked()
            append(incident, "ALERT_LINKED", actor, "Alert linked: ${alert.title}", alertDetails(alert), now)
            followAlertSeverity(incident, actor, now)
        }
    }

    fun unlinkAlert(
        actor: Actor,
        incidentId: UUID,
        alertId: UUID,
    ): Incident {
        val incident = open(actor, incidentId)
        val linked = store.alertIds(incidentId)
        if (alertId !in linked) throw AlertNotLinked()
        if (linked.size == 1) throw LastLinkedAlert()
        val alert = alerts.find(alertId)
        val now = clock.instant()
        return transactions.run {
            if (!store.unlink(incidentId, alertId)) throw AlertNotLinked()
            append(
                incident,
                "ALERT_UNLINKED",
                actor,
                "Alert unlinked: ${alert?.title ?: alertId}",
                mapOf("alertId" to alertId.toString()),
                now,
            )
            followAlertSeverity(incident, actor, now)
        }
    }

    /** Sets the severity by hand; from then on linking alerts no longer changes it. */
    fun changeSeverity(
        actor: Actor,
        incidentId: UUID,
        severity: Int,
        reason: String,
    ): Incident {
        val incident = open(actor, incidentId)
        val trimmed = reason.trim()
        val problem =
            when {
                severity !in 1..3 -> "Severity must be 1 (Critical), 2 (High) or 3 (Moderate)"
                trimmed.isEmpty() -> "A reason is required"
                trimmed.length > MAX_REASON_LENGTH -> "A reason has at most $MAX_REASON_LENGTH characters"
                severity == incident.severity -> "The incident already has this severity"
                else -> null
            }
        if (problem != null) throw InvalidSeverityChange(problem)
        val now = clock.instant()
        val changed = incident.copy(severity = severity, severityOverridden = true, updatedAt = now)
        transactions.run {
            if (!store.update(changed, incident.status)) throw ConcurrentIncidentChange()
            append(
                changed,
                "SEVERITY_CHANGED",
                actor,
                "Severity changed from SEV${incident.severity} to SEV$severity: $trimmed",
                mapOf("from" to incident.severity, "to" to severity, "reason" to trimmed),
                now,
            )
        }
        return changed
    }

    fun assignCommander(
        actor: Actor,
        incidentId: UUID,
        userId: UUID,
    ): Incident {
        val incident = authorized(actor, incidentId)
        val member = teamAccess.membersOf(incident.teamId).firstOrNull { it.userId == userId } ?: throw InvalidCommander()
        val now = clock.instant()
        val changed = incident.copy(commanderId = userId, updatedAt = now)
        transactions.run {
            if (!store.update(changed, incident.status)) throw ConcurrentIncidentChange()
            append(
                changed,
                "COMMANDER_CHANGED",
                actor,
                "${member.fullName} is now the commander",
                mapOf("commanderId" to userId.toString()),
                now,
            )
        }
        return changed
    }

    fun addNote(
        actor: Actor,
        incidentId: UUID,
        text: String,
    ): TimelineEntry {
        val incident = authorized(actor, incidentId)
        val trimmed = text.trim()
        if (trimmed.isEmpty()) throw InvalidNote("A note needs some text")
        if (trimmed.length > MAX_NOTE_LENGTH) throw InvalidNote("A note has at most $MAX_NOTE_LENGTH characters")
        val summary =
            trimmed
                .lineSequence()
                .first()
                .trim()
                .take(MAX_SUMMARY_LENGTH)
        return append(incident, "NOTE", actor, summary, mapOf("text" to trimmed), clock.instant())
    }

    private fun followAlertSeverity(
        incident: Incident,
        actor: Actor,
        now: Instant,
    ): Incident {
        val current = store.get(incident.id) ?: throw IncidentNotFound()
        if (current.severityOverridden) return current
        val severity = alerts.findAll(store.alertIds(incident.id)).minOfOrNull { it.severity } ?: return current
        if (severity == current.severity) return current
        val changed = current.copy(severity = severity, updatedAt = now)
        if (!store.update(changed, current.status)) throw ConcurrentIncidentChange()
        append(
            changed,
            "SEVERITY_CHANGED",
            actor,
            "Severity follows the linked alerts: SEV${current.severity} to SEV$severity",
            mapOf("from" to current.severity, "to" to severity),
            now,
        )
        return changed
    }

    private fun requireLinkable(alert: Alert) {
        if (alert.status == AlertStatus.CLOSED) throw InvalidIncident("Closed alerts cannot be linked")
        if (store.incidentOf(alert.id) != null) throw AlertAlreadyLinked()
    }

    private fun linkedAlerts(incidentId: UUID): List<Alert> {
        val ids = store.alertIds(incidentId)
        val byId = alerts.findAll(ids).associateBy { it.id }
        return ids.mapNotNull(byId::get)
    }

    private fun authorized(
        actor: Actor,
        incidentId: UUID,
    ): Incident {
        val incident = store.get(incidentId) ?: throw IncidentNotFound()
        authorization.requireMember(actor, incident.teamId)
        return incident
    }

    private fun open(
        actor: Actor,
        incidentId: UUID,
    ): Incident = authorized(actor, incidentId).also { if (it.status == IncidentStatus.CLOSED) throw IncidentClosed() }

    private fun append(
        incident: Incident,
        type: String,
        actor: Actor,
        summary: String,
        details: Map<String, Any?>,
        at: Instant,
    ): TimelineEntry = timeline.append(incident.id, NewTimelineEntry(type, actor.userId, summary, details, at))

    private fun alertDetails(alert: Alert) =
        mapOf(
            "alertId" to alert.id.toString(),
            "severity" to alert.severity,
            "serviceId" to alert.serviceId.toString(),
        )

    private fun IncidentStatus.label() = name.lowercase().replaceFirstChar(Char::uppercase)

    private companion object {
        const val LIST_LIMIT = 200
        const val MAX_TITLE_LENGTH = 200
        const val MAX_REASON_LENGTH = 1000
        const val MAX_NOTE_LENGTH = 10_000
        const val MAX_SUMMARY_LENGTH = 200
    }
}

/** Incident lifecycle: OPEN → INVESTIGATING → RESOLVED → CLOSED, and RESOLVED → INVESTIGATING to reopen. */
object IncidentRules {
    private val ALLOWED =
        setOf(
            IncidentStatus.OPEN to IncidentStatus.INVESTIGATING,
            IncidentStatus.INVESTIGATING to IncidentStatus.RESOLVED,
            IncidentStatus.RESOLVED to IncidentStatus.CLOSED,
            IncidentStatus.RESOLVED to IncidentStatus.INVESTIGATING,
        )

    fun canMove(
        from: IncidentStatus,
        to: IncidentStatus,
    ): Boolean = (from to to) in ALLOWED
}

class InvalidIncident(
    message: String,
) : ValidationFailed("INVALID_INCIDENT", message)

class InvalidSeverityChange(
    message: String,
) : ValidationFailed("INVALID_SEVERITY_CHANGE", message)

class InvalidNote(
    message: String,
) : ValidationFailed("INVALID_NOTE", message)

class InvalidCommander : ValidationFailed("INVALID_COMMANDER", "The commander must be a member of the incident's team")

class IncidentNotFound : NotFound("INCIDENT_NOT_FOUND", "No such incident was found")

class AlertNotLinked : NotFound("ALERT_NOT_LINKED", "The alert is not linked to this incident")

class IllegalIncidentTransition(
    from: IncidentStatus,
    to: IncidentStatus,
) : Conflict("ILLEGAL_INCIDENT_TRANSITION", "An incident cannot move from $from to $to")

class IncidentClosed : Conflict("INCIDENT_CLOSED", "The incident is closed")

class AlertAlreadyLinked : Conflict("ALERT_ALREADY_LINKED", "The alert is already linked to an incident")

class LastLinkedAlert : Conflict("LAST_LINKED_ALERT", "An incident keeps at least one alert")

class ConcurrentIncidentChange : Conflict("INCIDENT_CHANGED", "The incident was changed at the same time; reload and try again")
