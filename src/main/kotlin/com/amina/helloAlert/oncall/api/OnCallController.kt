package com.amina.helloAlert.oncall.api

import com.amina.helloAlert.identity.application.CurrentActor
import com.amina.helloAlert.oncall.application.OnCallAssignment
import com.amina.helloAlert.oncall.application.OnCallScheduling
import com.amina.helloAlert.oncall.application.OverrideDraft
import com.amina.helloAlert.oncall.application.OverrideView
import com.amina.helloAlert.oncall.application.RotationDraft
import com.amina.helloAlert.oncall.application.RotationView
import com.amina.helloAlert.oncall.application.SettingsDraft
import com.amina.helloAlert.oncall.application.SettingsView
import com.amina.helloAlert.oncall.application.ShiftView
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.security.SecurityRequirement
import io.swagger.v3.oas.annotations.tags.Tag
import org.springframework.format.annotation.DateTimeFormat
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
import java.time.Clock
import java.time.DayOfWeek
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.UUID

@RestController
@RequestMapping("/api/v1/teams/{teamId}/oncall")
@Tag(name = "oncall")
class OnCallController(
    private val currentActor: CurrentActor,
    private val oncall: OnCallScheduling,
    private val clock: Clock,
) {
    @GetMapping("/settings")
    @Operation(summary = "Read the team's on-call settings (team members)", security = [SecurityRequirement(name = "basicAuth")])
    fun settings(
        @PathVariable teamId: UUID,
    ): OnCallSettingsResponse = OnCallSettingsResponse.from(oncall.settings(currentActor.get(), teamId))

    @PutMapping("/settings")
    @Operation(
        summary = "Replace the team's on-call settings (team owner or administrator)",
        security = [SecurityRequirement(name = "basicAuth")],
    )
    fun updateSettings(
        @PathVariable teamId: UUID,
        @RequestBody request: UpdateOnCallSettingsRequest,
    ): OnCallSettingsResponse =
        OnCallSettingsResponse.from(
            oncall.updateSettings(
                currentActor.get(),
                teamId,
                SettingsDraft(request.timezone, request.handoffDay, request.handoffTime, request.ackTimeoutMinutes),
            ),
        )

    @GetMapping("/rotation")
    @Operation(summary = "Read the team's rotation order (team members)", security = [SecurityRequirement(name = "basicAuth")])
    fun rotation(
        @PathVariable teamId: UUID,
    ): RotationResponse = RotationResponse.from(oncall.rotation(currentActor.get(), teamId))

    @PutMapping("/rotation")
    @Operation(
        summary = "Replace the team's rotation order (team owner or administrator)",
        security = [SecurityRequirement(name = "basicAuth")],
    )
    fun updateRotation(
        @PathVariable teamId: UUID,
        @RequestBody request: UpdateRotationRequest,
    ): RotationResponse =
        RotationResponse.from(oncall.updateRotation(currentActor.get(), teamId, RotationDraft(request.userIds, request.startDate)))

    @GetMapping("/overrides")
    @Operation(summary = "List overrides that have not ended (team members)", security = [SecurityRequirement(name = "basicAuth")])
    fun overrides(
        @PathVariable teamId: UUID,
    ): List<OverrideResponse> = oncall.overrides(currentActor.get(), teamId).map(OverrideResponse::from)

    @PostMapping("/overrides")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Create an override (team owner or administrator)", security = [SecurityRequirement(name = "basicAuth")])
    fun createOverride(
        @PathVariable teamId: UUID,
        @RequestBody request: CreateOverrideRequest,
    ): OverrideResponse =
        OverrideResponse.from(
            oncall.createOverride(currentActor.get(), teamId, OverrideDraft(request.userId, request.startsAt, request.endsAt)),
        )

    @DeleteMapping("/overrides/{overrideId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Delete an override (team owner or administrator)", security = [SecurityRequirement(name = "basicAuth")])
    fun deleteOverride(
        @PathVariable teamId: UUID,
        @PathVariable overrideId: UUID,
    ) = oncall.deleteOverride(currentActor.get(), teamId, overrideId)

    @GetMapping("/shifts")
    @Operation(
        summary = "Computed shifts overlapping a range of at most 90 days (team members)",
        security = [SecurityRequirement(name = "basicAuth")],
    )
    fun shifts(
        @PathVariable teamId: UUID,
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) from: Instant?,
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) to: Instant?,
    ): ShiftListResponse {
        val actor = currentActor.get()
        val start = from ?: clock.instant()
        val end = to ?: start.plus(DEFAULT_RANGE)
        val shifts = oncall.shifts(actor, teamId, start, end)
        return ShiftListResponse(start, end, oncall.settings(teamId).timezone.id, shifts.map(ShiftResponse::from))
    }

    @GetMapping("/current")
    @Operation(summary = "Who is on call now (team members)", security = [SecurityRequirement(name = "basicAuth")])
    fun current(
        @PathVariable teamId: UUID,
    ): CurrentOnCallResponse {
        val shift = oncall.current(currentActor.get(), teamId)
        return CurrentOnCallResponse(clock.instant(), shift?.let(ShiftResponse::from))
    }

    private companion object {
        /** The calendar shows the next 8 weeks by default. */
        val DEFAULT_RANGE: Duration = Duration.ofDays(56)
    }
}

data class UpdateOnCallSettingsRequest(
    val timezone: String,
    val handoffDay: DayOfWeek,
    val handoffTime: String,
    val ackTimeoutMinutes: Int,
)

data class OnCallSettingsResponse(
    val timezone: String,
    val handoffDay: DayOfWeek,
    val handoffTime: String,
    val ackTimeoutMinutes: Long,
    val configured: Boolean,
) {
    companion object {
        private val TIME = DateTimeFormatter.ofPattern("HH:mm")

        fun from(view: SettingsView) =
            with(view.settings) {
                OnCallSettingsResponse(timezone.id, handoffDay, handoffTime.format(TIME), ackTimeout.toMinutes(), view.configured)
            }
    }
}

data class UpdateRotationRequest(
    val userIds: List<UUID>,
    val startDate: LocalDate,
)

data class RotationResponse(
    val startDate: LocalDate?,
    val members: List<RotationMemberResponse>,
) {
    companion object {
        fun from(view: RotationView) =
            RotationResponse(view.startDate, view.entries.map { RotationMemberResponse(it.userId, it.fullName, it.active) })
    }
}

data class RotationMemberResponse(
    val userId: UUID,
    val fullName: String?,
    val active: Boolean,
)

data class CreateOverrideRequest(
    val userId: UUID,
    val startsAt: Instant,
    val endsAt: Instant,
)

data class OverrideResponse(
    val id: UUID,
    val userId: UUID,
    val fullName: String?,
    val startsAt: Instant,
    val endsAt: Instant,
    val createdBy: UUID,
    val createdAt: Instant,
) {
    companion object {
        fun from(view: OverrideView) =
            with(view.override) { OverrideResponse(id, userId, view.fullName, startsAt, endsAt, createdBy, createdAt) }
    }
}

data class ShiftResponse(
    val userId: UUID,
    val fullName: String,
    val startsAt: Instant,
    val endsAt: Instant,
    val source: OnCallAssignment.Source,
    val overrideId: UUID?,
) {
    companion object {
        fun from(view: ShiftView) = with(view) { ShiftResponse(userId, fullName, startsAt, endsAt, source, overrideId) }
    }
}

data class ShiftListResponse(
    val from: Instant,
    val to: Instant,
    val timezone: String,
    val shifts: List<ShiftResponse>,
)

data class CurrentOnCallResponse(
    val at: Instant,
    val shift: ShiftResponse?,
)
