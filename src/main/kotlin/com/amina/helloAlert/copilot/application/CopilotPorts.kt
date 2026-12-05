package com.amina.helloAlert.copilot.application

import com.amina.helloAlert.copilot.domain.Confidence
import com.amina.helloAlert.copilot.domain.FallbackReason
import com.amina.helloAlert.copilot.domain.StepOutcome
import com.amina.helloAlert.copilot.domain.SuggestionMode
import java.time.Instant
import java.util.UUID

/** One "Suggest next steps" result for an incident. */
data class SuggestionSet(
    val id: UUID,
    val incidentId: UUID,
    val teamId: UUID,
    val mode: SuggestionMode,
    /** Set when [mode] is FALLBACK. */
    val fallbackReason: FallbackReason?,
    /** The chat model that chose the steps; null for fallback sets. */
    val modelId: String?,
    val createdBy: UUID,
    val createdAt: Instant,
    /** Ordered by position. */
    val steps: List<SuggestedStep>,
)

/**
 * A checked step. [command] is always the playbook template with only safe placeholder values substituted
 * (see `CommandTemplate`); it is null when the step points at a section without choosing a command.
 */
data class SuggestedStep(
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
    val outcome: RecordedOutcome? = null,
)

data class RecordedOutcome(
    val outcome: StepOutcome,
    val note: String?,
    /** Pasted command output (FAILED only), at most 20 KB. Stored, never logged. */
    val output: String?,
    val recordedBy: UUID,
    val recordedAt: Instant,
)

/** A step together with the set it belongs to. */
data class StepLocation(
    val setId: UUID,
    val incidentId: UUID,
    val step: SuggestedStep,
)

/** Persistence port for suggestion sets, their steps and step outcomes. */
interface SuggestionStore {
    fun insert(set: SuggestionSet)

    /** The incident's sets, newest first, at most [limit]. */
    fun listForIncident(
        incidentId: UUID,
        limit: Int,
    ): List<SuggestionSet>

    fun findStep(stepId: UUID): StepLocation?

    /** Records the outcome if the step has none yet; false if it already has one (or does not exist). */
    fun recordOutcome(
        stepId: UUID,
        outcome: RecordedOutcome,
    ): Boolean
}

/** Runs a block atomically (one database transaction in production). */
interface CopilotTransactions {
    fun <T> run(block: () -> T): T
}
