package com.amina.helloAlert.incidents.api

import com.amina.helloAlert.alerts.api.PersonResponse
import com.amina.helloAlert.alerts.domain.Alert
import com.amina.helloAlert.alerts.domain.AlertStatus
import com.amina.helloAlert.identity.application.CurrentActor
import com.amina.helloAlert.identity.application.UserDirectory
import com.amina.helloAlert.incidents.application.Incident
import com.amina.helloAlert.incidents.application.IncidentDetails
import com.amina.helloAlert.incidents.application.IncidentDraft
import com.amina.helloAlert.incidents.application.IncidentManagement
import com.amina.helloAlert.incidents.application.IncidentQuery
import com.amina.helloAlert.incidents.application.IncidentStatus
import com.amina.helloAlert.incidents.application.TimelineEntry
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.security.SecurityRequirement
import io.swagger.v3.oas.annotations.tags.Tag
import org.springframework.http.HttpStatus
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController
import java.time.Instant
import java.util.UUID

@RestController
@RequestMapping("/api/v1/incidents")
@Tag(name = "incidents")
class IncidentController(
    private val currentActor: CurrentActor,
    private val incidents: IncidentManagement,
    private val users: UserDirectory,
) {
    @GetMapping
    @Operation(summary = "Incidents of the caller's teams, newest first", security = [SecurityRequirement(name = "basicAuth")])
    fun list(
        @RequestParam(required = false) teamId: UUID?,
        @RequestParam(required = false) status: IncidentStatus?,
        @RequestParam(required = false) alertId: UUID?,
    ): List<IncidentResponse> = incidents.list(currentActor.get(), IncidentQuery(teamId, status, alertId)).map(IncidentResponse::from)

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Open an incident from alerts of one team (team members)", security = [SecurityRequirement(name = "basicAuth")])
    fun create(
        @RequestBody request: CreateIncidentRequest,
    ): IncidentDetailResponse {
        val actor = currentActor.get()
        val incident = incidents.create(actor, IncidentDraft(request.alertIds, request.title))
        return IncidentDetailResponse.from(incidents.details(actor, incident.id))
    }

    @GetMapping("/{incidentId}")
    @Operation(summary = "An incident with its linked alerts (team members)", security = [SecurityRequirement(name = "basicAuth")])
    fun get(
        @PathVariable incidentId: UUID,
    ): IncidentDetailResponse = IncidentDetailResponse.from(incidents.details(currentActor.get(), incidentId))

    @PostMapping("/{incidentId}/status")
    @Operation(summary = "Move the incident to another status (team members)", security = [SecurityRequirement(name = "basicAuth")])
    fun changeStatus(
        @PathVariable incidentId: UUID,
        @RequestBody request: ChangeIncidentStatusRequest,
    ): IncidentResponse = IncidentResponse.from(incidents.changeStatus(currentActor.get(), incidentId, request.status))

    @PostMapping("/{incidentId}/alerts")
    @Operation(summary = "Link an alert of the same team (team members)", security = [SecurityRequirement(name = "basicAuth")])
    fun linkAlert(
        @PathVariable incidentId: UUID,
        @RequestBody request: LinkAlertRequest,
    ): IncidentResponse = IncidentResponse.from(incidents.linkAlert(currentActor.get(), incidentId, request.alertId))

    @DeleteMapping("/{incidentId}/alerts/{alertId}")
    @Operation(summary = "Unlink an alert (team members)", security = [SecurityRequirement(name = "basicAuth")])
    fun unlinkAlert(
        @PathVariable incidentId: UUID,
        @PathVariable alertId: UUID,
    ): IncidentResponse = IncidentResponse.from(incidents.unlinkAlert(currentActor.get(), incidentId, alertId))

    @PostMapping("/{incidentId}/severity")
    @Operation(summary = "Override the severity with a reason (team members)", security = [SecurityRequirement(name = "basicAuth")])
    fun changeSeverity(
        @PathVariable incidentId: UUID,
        @RequestBody request: ChangeIncidentSeverityRequest,
    ): IncidentResponse = IncidentResponse.from(incidents.changeSeverity(currentActor.get(), incidentId, request.severity, request.reason))

    @PutMapping("/{incidentId}/commander")
    @Operation(summary = "Make a team member the commander (team members)", security = [SecurityRequirement(name = "basicAuth")])
    fun assignCommander(
        @PathVariable incidentId: UUID,
        @RequestBody request: AssignCommanderRequest,
    ): IncidentResponse = IncidentResponse.from(incidents.assignCommander(currentActor.get(), incidentId, request.userId))

    @GetMapping("/{incidentId}/timeline")
    @Operation(summary = "The incident timeline, oldest first (team members)", security = [SecurityRequirement(name = "basicAuth")])
    fun timeline(
        @PathVariable incidentId: UUID,
    ): List<TimelineEntryResponse> {
        val entries = incidents.timeline(currentActor.get(), incidentId)
        val names = users.findAll(entries.mapNotNull { it.actorId }.toSet()).associate { it.id to it.fullName }
        return entries.map { TimelineEntryResponse.from(it, names) }
    }

    @PostMapping("/{incidentId}/notes")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Add a note to the timeline (team members)", security = [SecurityRequirement(name = "basicAuth")])
    fun addNote(
        @PathVariable incidentId: UUID,
        @RequestBody request: AddNoteRequest,
    ): TimelineEntryResponse {
        val actor = currentActor.get()
        return TimelineEntryResponse.from(incidents.addNote(actor, incidentId, request.text), mapOf(actor.userId to actor.fullName))
    }
}

data class CreateIncidentRequest(
    val alertIds: List<UUID>,
    val title: String?,
)

data class ChangeIncidentStatusRequest(
    val status: IncidentStatus,
)

data class LinkAlertRequest(
    val alertId: UUID,
)

data class ChangeIncidentSeverityRequest(
    val severity: Int,
    val reason: String,
)

data class AssignCommanderRequest(
    val userId: UUID,
)

data class AddNoteRequest(
    val text: String,
)

data class IncidentResponse(
    val id: UUID,
    val teamId: UUID,
    val number: Long,
    /** e.g. INC-42. */
    val key: String,
    val title: String,
    val status: IncidentStatus,
    val severity: Int,
    val severityOverridden: Boolean,
    val commanderId: UUID?,
    val createdBy: UUID,
    val openedAt: Instant,
    val updatedAt: Instant,
    val resolvedAt: Instant?,
    val closedAt: Instant?,
) {
    companion object {
        fun from(i: Incident) =
            IncidentResponse(
                i.id,
                i.teamId,
                i.number,
                i.label,
                i.title,
                i.status,
                i.severity,
                i.severityOverridden,
                i.commanderId,
                i.createdBy,
                i.openedAt,
                i.updatedAt,
                i.resolvedAt,
                i.closedAt,
            )
    }
}

data class IncidentAlertResponse(
    val id: UUID,
    val title: String,
    val serviceId: UUID,
    val serviceName: String,
    val severity: Int,
    val status: AlertStatus,
    val createdAt: Instant,
) {
    companion object {
        fun from(a: Alert) = IncidentAlertResponse(a.id, a.title, a.serviceId, a.serviceName, a.severity, a.status, a.createdAt)
    }
}

data class IncidentDetailResponse(
    val incident: IncidentResponse,
    val teamName: String?,
    val commander: PersonResponse?,
    val alerts: List<IncidentAlertResponse>,
) {
    companion object {
        fun from(details: IncidentDetails) =
            IncidentDetailResponse(
                IncidentResponse.from(details.incident),
                details.alerts.firstOrNull()?.teamName,
                details.incident.commanderId?.let { PersonResponse(it, details.people[it]) },
                details.alerts.map(IncidentAlertResponse::from),
            )
    }
}

data class TimelineEntryResponse(
    val id: UUID,
    val sequence: Long,
    val type: String,
    val actor: PersonResponse?,
    val summary: String,
    val details: Map<String, Any?>,
    val occurredAt: Instant,
) {
    companion object {
        fun from(
            entry: TimelineEntry,
            names: Map<UUID, String>,
        ) = TimelineEntryResponse(
            entry.id,
            entry.sequence,
            entry.type,
            entry.actorId?.let { PersonResponse(it, names[it]) },
            entry.summary,
            entry.details,
            entry.occurredAt,
        )
    }
}
