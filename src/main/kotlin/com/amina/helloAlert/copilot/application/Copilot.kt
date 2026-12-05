package com.amina.helloAlert.copilot.application

import com.amina.helloAlert.copilot.domain.CommandTemplate
import com.amina.helloAlert.copilot.domain.Confidence
import com.amina.helloAlert.copilot.domain.FallbackReason
import com.amina.helloAlert.copilot.domain.SecretRedactor
import com.amina.helloAlert.copilot.domain.StepOutcome
import com.amina.helloAlert.copilot.domain.SuggestionMode
import com.amina.helloAlert.identity.application.Actor
import com.amina.helloAlert.identity.application.TeamAuthorization
import com.amina.helloAlert.incidents.application.IncidentNotFound
import com.amina.helloAlert.incidents.application.IncidentReader
import com.amina.helloAlert.incidents.application.IncidentStatus
import com.amina.helloAlert.incidents.application.IncidentTimeline
import com.amina.helloAlert.incidents.application.IncidentView
import com.amina.helloAlert.incidents.application.NewTimelineEntry
import com.amina.helloAlert.integrations.llm.ChatModel
import com.amina.helloAlert.integrations.llm.LlmUnavailable
import com.amina.helloAlert.knowledge.application.KnowledgeRetriever
import com.amina.helloAlert.knowledge.application.PlaybookCatalog
import com.amina.helloAlert.knowledge.application.SourceType
import com.amina.helloAlert.shared.api.Conflict
import com.amina.helloAlert.shared.api.NotFound
import com.amina.helloAlert.shared.api.ValidationFailed
import org.slf4j.LoggerFactory
import java.time.Clock
import java.util.UUID

/** What the engineer reports for a step. [output] is allowed for FAILED only. */
data class OutcomeReport(
    val outcome: StepOutcome,
    val output: String?,
    val note: String?,
) {
    companion object {
        const val MAX_OUTPUT_BYTES = 20 * 1024
        const val MAX_NOTE_LENGTH = 2_000
    }
}

/**
 * Runbook copilot use cases for members of the incident's team (and the administrator): suggest next steps
 * (model + [StepGuard], or the retrieval fallback), list the suggestion history and record step outcomes on the
 * incident timeline. Closed incidents are read-only (409 INCIDENT_CLOSED).
 */
class Copilot(
    private val incidents: IncidentReader,
    private val timeline: IncidentTimeline,
    private val retriever: KnowledgeRetriever,
    private val catalog: PlaybookCatalog,
    private val chat: ChatModel,
    private val store: SuggestionStore,
    private val authorization: TeamAuthorization,
    private val transactions: CopilotTransactions,
    private val clock: Clock,
) {
    private val log = LoggerFactory.getLogger(javaClass)
    private val guard = StepGuard(catalog)

    fun suggest(
        actor: Actor,
        incidentId: UUID,
    ): SuggestionSet {
        val incident = openIncident(actor, incidentId)
        val query = query(incident)
        val serviceId = incident.alerts.firstOrNull()?.serviceId ?: incident.serviceIds.firstOrNull()
        // Searched separately, so approved postmortems of similar incidents never crowd the playbooks out.
        val playbookHits = retriever.search(incident.teamId, query, SEARCH_LIMIT, serviceId, SourceType.PLAYBOOK)
        val candidates =
            playbookHits
                .filter { it.sourceType == SourceType.PLAYBOOK }
                .distinctBy { it.sourceId to it.sectionId }
                .mapNotNull { hit ->
                    val playbook = catalog.get(hit.sourceId)?.takeIf { it.teamId == incident.teamId } ?: return@mapNotNull null
                    playbook.sections.firstOrNull { it.id == hit.sectionId }?.let { Candidate(playbook, it, hit.excerpt) }
                }
        val (drafts, reason) =
            if (candidates.isEmpty()) {
                emptyList<StepDraft>() to FallbackReason.NO_MATCHING_PLAYBOOKS
            } else {
                val prior = store.listForIncident(incident.id, PRIOR_SETS).flatMap { it.steps }.filter { it.outcome != null }
                val postmortems = retriever.search(incident.teamId, query, POSTMORTEM_LIMIT, serviceId, SourceType.POSTMORTEM)
                when (val proposed = askModel(CopilotPrompt.request(incident, candidates, postmortems, prior))) {
                    is ModelAnswer.Steps ->
                        guard.check(incident.teamId, proposed.steps).let {
                            if (it.isEmpty()) {
                                fallback(candidates) to
                                    FallbackReason.NO_VALID_STEPS
                            } else {
                                it to null
                            }
                        }
                    is ModelAnswer.Failed -> fallback(candidates) to proposed.reason
                }
            }
        val set =
            SuggestionSet(
                id = UUID.randomUUID(),
                incidentId = incident.id,
                teamId = incident.teamId,
                mode = if (reason == null) SuggestionMode.AI else SuggestionMode.FALLBACK,
                fallbackReason = reason,
                modelId = if (reason == null) chat.modelId else null,
                createdBy = actor.userId,
                createdAt = clock.instant(),
                steps = drafts.mapIndexed { index, draft -> draft.toStep(UUID.randomUUID(), index + 1) },
            )
        transactions.run { store.insert(set) }
        log.info("Copilot set {} for incident {}: mode {}, reason {}, {} steps", set.id, incident.id, set.mode, reason, set.steps.size)
        return set
    }

    fun history(
        actor: Actor,
        incidentId: UUID,
    ): List<SuggestionSet> {
        authorized(actor, incidentId)
        return store.listForIncident(incidentId, HISTORY_LIMIT)
    }

    fun recordOutcome(
        actor: Actor,
        incidentId: UUID,
        stepId: UUID,
        report: OutcomeReport,
    ): SuggestedStep {
        val incident = openIncident(actor, incidentId)
        val location = store.findStep(stepId)?.takeIf { it.incidentId == incident.id } ?: throw CopilotStepNotFound()
        val outcome = validated(actor, report)
        val step = location.step
        transactions.run {
            if (!store.recordOutcome(stepId, outcome)) throw StepOutcomeAlreadyRecorded()
            timeline.append(
                incident.id,
                NewTimelineEntry(
                    type = "COPILOT_STEP_${outcome.outcome.name}",
                    actorId = actor.userId,
                    summary = "Copilot step ${VERBS.getValue(outcome.outcome)}: ${step.sectionHeading}",
                    details =
                        mapOf(
                            "suggestionSetId" to location.setId.toString(),
                            "stepId" to step.id.toString(),
                            "playbookId" to step.playbookId.toString(),
                            "playbookTitle" to step.playbookTitle,
                            "sectionId" to step.sectionId,
                            "sectionHeading" to step.sectionHeading,
                            "commandId" to step.commandId,
                            "command" to step.command,
                            "note" to outcome.note,
                            "hasOutput" to (outcome.output != null),
                        ),
                    occurredAt = outcome.recordedAt,
                ),
            )
        }
        log.info("Copilot step {} of incident {} recorded as {}", stepId, incident.id, outcome.outcome)
        return step.copy(outcome = outcome)
    }

    private fun validated(
        actor: Actor,
        report: OutcomeReport,
    ): RecordedOutcome {
        val output = report.output?.takeIf(String::isNotBlank)
        val note = report.note?.trim()?.takeIf(String::isNotEmpty)
        when {
            output != null && report.outcome != StepOutcome.FAILED -> throw InvalidStepOutcome("Only a failed step takes pasted output")
            output != null && output.toByteArray(Charsets.UTF_8).size > OutcomeReport.MAX_OUTPUT_BYTES ->
                throw InvalidStepOutcome("Pasted output has at most 20 KB")
            note != null && note.length > OutcomeReport.MAX_NOTE_LENGTH ->
                throw InvalidStepOutcome("A note has at most ${OutcomeReport.MAX_NOTE_LENGTH} characters")
        }
        return RecordedOutcome(report.outcome, note, output, actor.userId, clock.instant())
    }

    private sealed interface ModelAnswer {
        data class Steps(
            val steps: List<ProposedStep>,
        ) : ModelAnswer

        data class Failed(
            val reason: FallbackReason,
        ) : ModelAnswer
    }

    private fun askModel(request: com.amina.helloAlert.integrations.llm.ChatRequest): ModelAnswer =
        try {
            ModelAnswer.Steps(CopilotModelOutput.parse(chat.complete(request).content))
        } catch (e: InvalidModelOutput) {
            log.warn("Copilot model output rejected: {}", e.message)
            ModelAnswer.Failed(FallbackReason.INVALID_MODEL_OUTPUT)
        } catch (e: LlmUnavailable) {
            log.warn("Copilot model unavailable ({})", e.code)
            ModelAnswer.Failed(FallbackReason.LLM_UNAVAILABLE)
        } catch (e: RuntimeException) {
            log.warn("Copilot model call failed: {}", e.javaClass.simpleName)
            ModelAnswer.Failed(FallbackReason.LLM_UNAVAILABLE)
        }

    /** The retrieved sections in rank order, one step per command (or per section without commands), unfilled. */
    private fun fallback(candidates: List<Candidate>): List<StepDraft> =
        candidates
            .flatMap { (playbook, section) ->
                val base =
                    StepDraft(
                        playbook.id,
                        playbook.title,
                        section.id,
                        section.heading.ifEmpty { playbook.title },
                        null,
                        null,
                        null,
                        emptyMap(),
                        emptyList(),
                        FALLBACK_RATIONALE,
                        Confidence.LOW,
                        null,
                        emptyList(),
                    )
                if (section.commands.isEmpty()) {
                    listOf(base)
                } else {
                    section.commands.map { command ->
                        val rendered = CommandTemplate.render(command.template, emptyMap())
                        base.copy(
                            commandId = command.id,
                            language = command.language,
                            command = rendered.text,
                            unfilledPlaceholders = rendered.unfilled,
                            unknowns = rendered.unfilled,
                        )
                    }
                }
            }.take(StepGuard.MAX_STEPS)

    private fun query(incident: IncidentView): String =
        SecretRedactor.redact(
            (listOf(incident.title) + incident.alerts.flatMap { listOf(it.title, it.description) })
                .filter(String::isNotBlank)
                .distinct()
                .joinToString("\n")
                .take(MAX_QUERY_LENGTH),
        )

    private fun authorized(
        actor: Actor,
        incidentId: UUID,
    ): IncidentView {
        val incident = incidents.get(incidentId) ?: throw IncidentNotFound()
        authorization.requireMember(actor, incident.teamId)
        return incident
    }

    private fun openIncident(
        actor: Actor,
        incidentId: UUID,
    ): IncidentView = authorized(actor, incidentId).also { if (it.status == IncidentStatus.CLOSED) throw CopilotIncidentClosed() }

    companion object {
        const val SEARCH_LIMIT = 8
        const val POSTMORTEM_LIMIT = 3
        const val PRIOR_SETS = 5
        const val HISTORY_LIMIT = 20
        const val MAX_QUERY_LENGTH = 1_000
        const val FALLBACK_RATIONALE = "Matched the incident by search; not ranked by the AI model."
        private val VERBS = mapOf(StepOutcome.RAN to "ran", StepOutcome.FAILED to "failed", StepOutcome.SKIPPED to "skipped")
    }
}

class CopilotIncidentClosed : Conflict("INCIDENT_CLOSED", "The incident is closed")

class CopilotStepNotFound : NotFound("COPILOT_STEP_NOT_FOUND", "No such copilot step was found for this incident")

class StepOutcomeAlreadyRecorded : Conflict("STEP_OUTCOME_ALREADY_RECORDED", "This step already has an outcome")

class InvalidStepOutcome(
    message: String,
) : ValidationFailed("INVALID_STEP_OUTCOME", message)
