package com.amina.helloAlert.copilot.api

import com.amina.helloAlert.copilot.application.Copilot
import com.amina.helloAlert.copilot.application.OutcomeReport
import com.amina.helloAlert.copilot.application.RecordedOutcome
import com.amina.helloAlert.copilot.application.SuggestedStep
import com.amina.helloAlert.copilot.application.SuggestionSet
import com.amina.helloAlert.copilot.domain.Confidence
import com.amina.helloAlert.copilot.domain.FallbackReason
import com.amina.helloAlert.copilot.domain.StepOutcome
import com.amina.helloAlert.copilot.domain.SuggestionMode
import com.amina.helloAlert.identity.application.CurrentActor
import com.amina.helloAlert.identity.application.UserDirectory
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.security.SecurityRequirement
import io.swagger.v3.oas.annotations.tags.Tag
import org.springframework.http.HttpStatus
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController
import java.time.Instant
import java.util.UUID

@RestController
@RequestMapping("/api/v1/incidents/{incidentId}/copilot")
@Tag(name = "copilot")
class CopilotController(
    private val currentActor: CurrentActor,
    private val copilot: Copilot,
    private val users: UserDirectory,
) {
    @PostMapping("/suggestions")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(
        summary = "Suggest next playbook steps for the incident (team members)",
        security = [SecurityRequirement(name = "basicAuth")],
    )
    fun suggest(
        @PathVariable incidentId: UUID,
    ): SuggestionSetResponse {
        val set = copilot.suggest(currentActor.get(), incidentId)
        return SuggestionSetResponse.from(set, names(listOf(set)))
    }

    @GetMapping("/suggestions")
    @Operation(
        summary = "Earlier suggestion sets with step outcomes, newest first (team members)",
        security = [SecurityRequirement(name = "basicAuth")],
    )
    fun history(
        @PathVariable incidentId: UUID,
    ): List<SuggestionSetResponse> {
        val sets = copilot.history(currentActor.get(), incidentId)
        val names = names(sets)
        return sets.map { SuggestionSetResponse.from(it, names) }
    }

    @PostMapping("/steps/{stepId}/outcome")
    @Operation(
        summary = "Record that a step ran, failed or was skipped (team members)",
        security = [SecurityRequirement(name = "basicAuth")],
    )
    fun recordOutcome(
        @PathVariable incidentId: UUID,
        @PathVariable stepId: UUID,
        @RequestBody request: RecordOutcomeRequest,
    ): CopilotStepResponse {
        val actor = currentActor.get()
        val step = copilot.recordOutcome(actor, incidentId, stepId, OutcomeReport(request.outcome, request.output, request.note))
        return CopilotStepResponse.from(step, mapOf(actor.userId to actor.fullName))
    }

    private fun names(sets: List<SuggestionSet>): Map<UUID, String> {
        val ids = sets.flatMap { set -> listOf(set.createdBy) + set.steps.mapNotNull { it.outcome?.recordedBy } }.toSet()
        return users.findAll(ids).associate { it.id to it.fullName }
    }
}

data class RecordOutcomeRequest(
    val outcome: StepOutcome,
    /** FAILED only; at most 20 KB. */
    val output: String? = null,
    val note: String? = null,
)

data class CopilotPersonResponse(
    val userId: UUID,
    /** Null if the account was deactivated. */
    val fullName: String?,
)

data class SuggestionSetResponse(
    val id: UUID,
    val incidentId: UUID,
    val mode: SuggestionMode,
    val fallbackReason: FallbackReason?,
    /** A human-readable explanation for fallback sets. */
    val notice: String?,
    val modelId: String?,
    val createdBy: CopilotPersonResponse,
    val createdAt: Instant,
    val steps: List<CopilotStepResponse>,
) {
    companion object {
        fun from(
            set: SuggestionSet,
            names: Map<UUID, String>,
        ) = SuggestionSetResponse(
            set.id,
            set.incidentId,
            set.mode,
            set.fallbackReason,
            set.fallbackReason?.notice,
            set.modelId,
            CopilotPersonResponse(set.createdBy, names[set.createdBy]),
            set.createdAt,
            set.steps.map { CopilotStepResponse.from(it, names) },
        )
    }
}

data class CopilotStepResponse(
    val id: UUID,
    val position: Int,
    val playbookId: UUID,
    val playbookTitle: String,
    val sectionId: String,
    val sectionHeading: String,
    val commandId: String?,
    val language: String?,
    val command: String?,
    val placeholderValues: Map<String, String>,
    val unfilledPlaceholders: List<String>,
    val rationale: String,
    val confidence: Confidence,
    val expectedOutcome: String?,
    val unknowns: List<String>,
    val outcome: CopilotOutcomeResponse?,
) {
    companion object {
        fun from(
            step: SuggestedStep,
            names: Map<UUID, String>,
        ) = CopilotStepResponse(
            step.id,
            step.position,
            step.playbookId,
            step.playbookTitle,
            step.sectionId,
            step.sectionHeading,
            step.commandId,
            step.language,
            step.command,
            step.placeholderValues,
            step.unfilledPlaceholders,
            step.rationale,
            step.confidence,
            step.expectedOutcome,
            step.unknowns,
            step.outcome?.let { CopilotOutcomeResponse.from(it, names) },
        )
    }
}

data class CopilotOutcomeResponse(
    val outcome: StepOutcome,
    val note: String?,
    val output: String?,
    val recordedBy: CopilotPersonResponse,
    val recordedAt: Instant,
) {
    companion object {
        fun from(
            outcome: RecordedOutcome,
            names: Map<UUID, String>,
        ) = CopilotOutcomeResponse(
            outcome.outcome,
            outcome.note,
            outcome.output,
            CopilotPersonResponse(outcome.recordedBy, names[outcome.recordedBy]),
            outcome.recordedAt,
        )
    }
}
