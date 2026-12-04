package com.amina.helloAlert.alerts.api

import com.amina.helloAlert.alerts.application.AlertDetails
import com.amina.helloAlert.alerts.application.AlertDraft
import com.amina.helloAlert.alerts.application.AlertQuery
import com.amina.helloAlert.alerts.application.Alerting
import com.amina.helloAlert.alerts.domain.Alert
import com.amina.helloAlert.alerts.domain.AlertEvent
import com.amina.helloAlert.alerts.domain.AlertEventType
import com.amina.helloAlert.alerts.domain.AlertStatus
import com.amina.helloAlert.alerts.domain.RoutingState
import com.amina.helloAlert.alerts.domain.RoutingStep
import com.amina.helloAlert.identity.application.CurrentActor
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.security.SecurityRequirement
import io.swagger.v3.oas.annotations.tags.Tag
import org.springframework.http.HttpStatus
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController
import java.time.Instant
import java.util.UUID

@RestController
@RequestMapping("/api/v1/alerts")
@Tag(name = "alerts")
class AlertController(
    private val currentActor: CurrentActor,
    private val alerting: Alerting,
) {
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Report an alert (any authenticated user)", security = [SecurityRequirement(name = "basicAuth")])
    fun create(
        @RequestBody request: CreateAlertRequest,
    ): AlertResponse =
        AlertResponse.from(
            alerting.create(
                currentActor.get(),
                AlertDraft(request.title, request.description.orEmpty(), request.serviceId, request.severity),
            ),
        )

    @GetMapping
    @Operation(
        summary = "Alerts of the caller's teams and alerts the caller reported, newest first",
        security = [SecurityRequirement(name = "basicAuth")],
    )
    fun list(
        @RequestParam(required = false) teamId: UUID?,
        @RequestParam(required = false) status: AlertStatus?,
        @RequestParam(required = false) severity: Int?,
        @RequestParam(required = false, defaultValue = "false") mine: Boolean,
    ): List<AlertResponse> = alerting.list(currentActor.get(), AlertQuery(teamId, status, severity, mine)).map(AlertResponse::from)

    @GetMapping("/{alertId}")
    @Operation(
        summary = "An alert with its routing and audit history (team members, reporter)",
        security = [SecurityRequirement(name = "basicAuth")],
    )
    fun get(
        @PathVariable alertId: UUID,
    ): AlertDetailResponse = AlertDetailResponse.from(alerting.get(currentActor.get(), alertId))

    @PostMapping("/{alertId}/acknowledge")
    @Operation(summary = "Acknowledge an alert, stopping escalation (team members)", security = [SecurityRequirement(name = "basicAuth")])
    fun acknowledge(
        @PathVariable alertId: UUID,
    ): AlertResponse = AlertResponse.from(alerting.acknowledge(currentActor.get(), alertId))

    @PostMapping("/{alertId}/resolve")
    @Operation(summary = "Resolve an acknowledged alert (team members)", security = [SecurityRequirement(name = "basicAuth")])
    fun resolve(
        @PathVariable alertId: UUID,
    ): AlertResponse = AlertResponse.from(alerting.resolve(currentActor.get(), alertId))

    @PostMapping("/{alertId}/close")
    @Operation(summary = "Close a resolved alert (team members)", security = [SecurityRequirement(name = "basicAuth")])
    fun close(
        @PathVariable alertId: UUID,
    ): AlertResponse = AlertResponse.from(alerting.close(currentActor.get(), alertId))

    @PostMapping("/{alertId}/severity")
    @Operation(summary = "Change the severity with a reason (team members)", security = [SecurityRequirement(name = "basicAuth")])
    fun changeSeverity(
        @PathVariable alertId: UUID,
        @RequestBody request: ChangeSeverityRequest,
    ): AlertResponse = AlertResponse.from(alerting.changeSeverity(currentActor.get(), alertId, request.severity, request.reason))
}

data class CreateAlertRequest(
    val title: String,
    val description: String?,
    val serviceId: UUID,
    val severity: Int,
)

data class ChangeSeverityRequest(
    val severity: Int,
    val reason: String,
)

data class AlertResponse(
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
    val acknowledgedAt: Instant?,
    val acknowledgedBy: UUID?,
    val resolvedAt: Instant?,
    val resolvedBy: UUID?,
    val closedAt: Instant?,
    val closedBy: UUID?,
) {
    companion object {
        fun from(a: Alert) =
            AlertResponse(
                a.id,
                a.teamId,
                a.teamName,
                a.serviceId,
                a.serviceName,
                a.title,
                a.description,
                a.severity,
                a.status,
                a.routingState,
                a.reporterId,
                a.createdAt,
                a.updatedAt,
                a.acknowledgedAt,
                a.acknowledgedBy,
                a.resolvedAt,
                a.resolvedBy,
                a.closedAt,
                a.closedBy,
            )
    }
}

data class PersonResponse(
    val userId: UUID,
    /** Null if the account was deactivated. */
    val fullName: String?,
)

data class AlertEventResponse(
    val id: UUID,
    val type: AlertEventType,
    val actor: PersonResponse?,
    val occurredAt: Instant,
    val step: RoutingStep?,
    val recipients: List<PersonResponse>,
    val fromSeverity: Int?,
    val toSeverity: Int?,
    val note: String?,
)

data class AlertDetailResponse(
    val alert: AlertResponse,
    val reporter: PersonResponse,
    val history: List<AlertEventResponse>,
    val nextEscalationAt: Instant?,
) {
    companion object {
        fun from(details: AlertDetails): AlertDetailResponse {
            fun person(id: UUID) = PersonResponse(id, details.people[id])

            fun event(e: AlertEvent) =
                AlertEventResponse(
                    e.id,
                    e.type,
                    e.actorId?.let(::person),
                    e.occurredAt,
                    e.step,
                    e.recipientIds.map(::person),
                    e.fromSeverity,
                    e.toSeverity,
                    e.note,
                )
            return AlertDetailResponse(
                AlertResponse.from(details.alert),
                person(details.alert.reporterId),
                details.events.map(::event),
                details.nextEscalationAt,
            )
        }
    }
}
