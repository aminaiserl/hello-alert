package com.amina.helloAlert.copilot.application

import com.amina.helloAlert.copilot.domain.CommandTemplate
import com.amina.helloAlert.copilot.domain.Confidence
import com.amina.helloAlert.knowledge.application.PlaybookCatalog
import java.util.UUID

/** A step that passed [StepGuard]; it becomes a [SuggestedStep] once it has an id and position. */
data class StepDraft(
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
) {
    fun toStep(
        id: UUID,
        position: Int,
    ) = SuggestedStep(
        id,
        position,
        playbookId,
        playbookTitle,
        sectionId,
        sectionHeading,
        commandId,
        language,
        command,
        placeholderValues,
        unfilledPlaceholders,
        rationale,
        confidence,
        expectedOutcome,
        unknowns,
    )
}

/**
 * The server-side guard between the model and the engineer. A proposed step survives only if its playbook is
 * an active playbook of [teamId], its section exists in it and its command (if any) exists in that section.
 * The command text is always the stored template rendered by [CommandTemplate]: the model contributes
 * placeholder values only, and an unsafe value leaves its placeholder visible and listed as unknown.
 */
class StepGuard(
    private val catalog: PlaybookCatalog,
) {
    fun check(
        teamId: UUID,
        proposals: List<ProposedStep>,
    ): List<StepDraft> =
        proposals
            .mapNotNull { checkOne(teamId, it) }
            .distinctBy { Triple(it.playbookId, it.sectionId, it.commandId) }
            .take(MAX_STEPS)

    private fun checkOne(
        teamId: UUID,
        proposal: ProposedStep,
    ): StepDraft? {
        val playbookId = runCatching { UUID.fromString(proposal.playbookId) }.getOrNull() ?: return null
        val playbook = catalog.get(playbookId)?.takeIf { it.teamId == teamId } ?: return null
        val section = playbook.sections.firstOrNull { it.id == proposal.sectionId } ?: return null
        val command =
            proposal.commandId?.let { id -> section.commands.firstOrNull { it.id == id } ?: return null }
        val rendered =
            command?.let { c ->
                val values = proposal.placeholderValues.filterKeys { it in c.placeholders }.mapNotNull { (k, v) -> v?.let { k to it } }
                CommandTemplate.render(c.template, values.toMap())
            }
        return StepDraft(
            playbookId = playbook.id,
            playbookTitle = playbook.title,
            sectionId = section.id,
            sectionHeading = section.heading.ifEmpty { playbook.title },
            commandId = command?.id,
            language = command?.language,
            command = rendered?.text,
            placeholderValues = rendered?.filled.orEmpty(),
            unfilledPlaceholders = rendered?.unfilled.orEmpty(),
            rationale = proposal.rationale,
            confidence = proposal.confidence,
            expectedOutcome = proposal.expectedOutcome,
            unknowns = (proposal.unknowns + rendered?.unfilled.orEmpty()).distinct(),
        )
    }

    companion object {
        const val MAX_STEPS = 5
    }
}
