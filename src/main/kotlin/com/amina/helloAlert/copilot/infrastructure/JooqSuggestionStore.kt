package com.amina.helloAlert.copilot.infrastructure

import com.amina.helloAlert.copilot.application.CopilotTransactions
import com.amina.helloAlert.copilot.application.RecordedOutcome
import com.amina.helloAlert.copilot.application.StepLocation
import com.amina.helloAlert.copilot.application.SuggestedStep
import com.amina.helloAlert.copilot.application.SuggestionSet
import com.amina.helloAlert.copilot.application.SuggestionStore
import com.amina.helloAlert.copilot.domain.Confidence
import com.amina.helloAlert.copilot.domain.FallbackReason
import com.amina.helloAlert.copilot.domain.StepOutcome
import com.amina.helloAlert.copilot.domain.SuggestionMode
import org.jooq.DSLContext
import org.jooq.Record
import org.springframework.stereotype.Component
import org.springframework.stereotype.Repository
import tools.jackson.databind.json.JsonMapper
import tools.jackson.module.kotlin.readValue
import java.sql.Timestamp
import java.util.UUID

/** PostgreSQL [SuggestionStore] (tables from `V700__copilot_suggestions.sql`). */
@Repository
class JooqSuggestionStore(
    private val dsl: DSLContext,
) : SuggestionStore {
    private val json: JsonMapper = JsonMapper.builder().build()

    override fun insert(set: SuggestionSet) {
        dsl.transaction { _ ->
            dsl.execute(
                """
                INSERT INTO copilot_suggestion_sets (id, incident_id, team_id, mode, fallback_reason, model_id, created_by, created_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                """.trimIndent(),
                set.id,
                set.incidentId,
                set.teamId,
                set.mode.name,
                set.fallbackReason?.name,
                set.modelId,
                set.createdBy,
                Timestamp.from(set.createdAt),
            )
            set.steps.forEach { step ->
                dsl.execute(
                    """
                    INSERT INTO copilot_steps (id, set_id, position, playbook_id, playbook_title, section_id, section_heading, command_id,
                        language, command, placeholder_values, unfilled_placeholders, rationale, confidence, expected_outcome, unknowns,
                        outcome, outcome_note, outcome_output, outcome_by, outcome_at)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?::jsonb, ?::jsonb, ?, ?, ?, ?::jsonb, ?, ?, ?, ?, ?)
                    """.trimIndent(),
                    step.id,
                    set.id,
                    step.position,
                    step.playbookId,
                    step.playbookTitle,
                    step.sectionId,
                    step.sectionHeading,
                    step.commandId,
                    step.language,
                    step.command,
                    json.writeValueAsString(step.placeholderValues),
                    json.writeValueAsString(step.unfilledPlaceholders),
                    step.rationale,
                    step.confidence.name,
                    step.expectedOutcome,
                    json.writeValueAsString(step.unknowns),
                    step.outcome?.outcome?.name,
                    step.outcome?.note,
                    step.outcome?.output,
                    step.outcome?.recordedBy,
                    step.outcome?.recordedAt?.let(Timestamp::from),
                )
            }
        }
    }

    override fun listForIncident(
        incidentId: UUID,
        limit: Int,
    ): List<SuggestionSet> {
        val sets =
            dsl.fetch(
                """
                SELECT id, incident_id, team_id, mode, fallback_reason, model_id, created_by, created_at
                FROM copilot_suggestion_sets WHERE incident_id = ? ORDER BY created_at DESC, seq DESC LIMIT ?
                """.trimIndent(),
                incidentId,
                limit,
            )
        if (sets.isEmpty()) return emptyList()
        val setIds = sets.map { it.get("id", UUID::class.java) }
        val steps =
            dsl
                .fetch(
                    "$SELECT_STEP WHERE s.set_id = ANY(?::uuid[]) ORDER BY s.position",
                    setIds.joinToString(",", "{", "}"),
                ).groupBy({ it.get("set_id", UUID::class.java) }, ::toStep)
        return sets.map { record ->
            val id = record.get("id", UUID::class.java)
            SuggestionSet(
                id = id,
                incidentId = record.get("incident_id", UUID::class.java),
                teamId = record.get("team_id", UUID::class.java),
                mode = SuggestionMode.valueOf(record.get("mode", String::class.java)),
                fallbackReason = record.get("fallback_reason", String::class.java)?.let(FallbackReason::valueOf),
                modelId = record.get("model_id", String::class.java),
                createdBy = record.get("created_by", UUID::class.java),
                createdAt = record.get("created_at", Timestamp::class.java).toInstant(),
                steps = steps[id].orEmpty(),
            )
        }
    }

    override fun findStep(stepId: UUID): StepLocation? =
        dsl
            .fetchOptional("$SELECT_STEP WHERE s.id = ?", stepId)
            .map { StepLocation(it.get("set_id", UUID::class.java), it.get("incident_id", UUID::class.java), toStep(it)) }
            .orElse(null)

    override fun recordOutcome(
        stepId: UUID,
        outcome: RecordedOutcome,
    ): Boolean =
        dsl.execute(
            """
            UPDATE copilot_steps SET outcome = ?, outcome_note = ?, outcome_output = ?, outcome_by = ?, outcome_at = ?
            WHERE id = ? AND outcome IS NULL
            """.trimIndent(),
            outcome.outcome.name,
            outcome.note,
            outcome.output,
            outcome.recordedBy,
            Timestamp.from(outcome.recordedAt),
            stepId,
        ) == 1

    private fun toStep(record: Record) =
        SuggestedStep(
            id = record.get("id", UUID::class.java),
            position = record.get("position", Int::class.java),
            playbookId = record.get("playbook_id", UUID::class.java),
            playbookTitle = record.get("playbook_title", String::class.java),
            sectionId = record.get("section_id", String::class.java),
            sectionHeading = record.get("section_heading", String::class.java),
            commandId = record.get("command_id", String::class.java),
            language = record.get("language", String::class.java),
            command = record.get("command", String::class.java),
            placeholderValues = json.readValue(record.get("placeholder_values", String::class.java)),
            unfilledPlaceholders = json.readValue(record.get("unfilled_placeholders", String::class.java)),
            rationale = record.get("rationale", String::class.java),
            confidence = Confidence.valueOf(record.get("confidence", String::class.java)),
            expectedOutcome = record.get("expected_outcome", String::class.java),
            unknowns = json.readValue(record.get("unknowns", String::class.java)),
            outcome =
                record.get("outcome", String::class.java)?.let {
                    RecordedOutcome(
                        outcome = StepOutcome.valueOf(it),
                        note = record.get("outcome_note", String::class.java),
                        output = record.get("outcome_output", String::class.java),
                        recordedBy = record.get("outcome_by", UUID::class.java),
                        recordedAt = record.get("outcome_at", Timestamp::class.java).toInstant(),
                    )
                },
        )

    private companion object {
        const val SELECT_STEP =
            "SELECT s.id, s.set_id, c.incident_id, s.position, s.playbook_id, s.playbook_title, s.section_id, s.section_heading, " +
                "s.command_id, s.language, s.command, s.placeholder_values::text AS placeholder_values, " +
                "s.unfilled_placeholders::text AS unfilled_placeholders, s.rationale, s.confidence, s.expected_outcome, " +
                "s.unknowns::text AS unknowns, s.outcome, s.outcome_note, s.outcome_output, s.outcome_by, s.outcome_at " +
                "FROM copilot_steps s JOIN copilot_suggestion_sets c ON c.id = s.set_id"
    }
}

/** Runs the block in one database transaction; jOOQ calls inside it (also other modules') join it. */
@Component
class JooqCopilotTransactions(
    private val dsl: DSLContext,
) : CopilotTransactions {
    override fun <T> run(block: () -> T): T = dsl.transactionResult { _ -> block() }
}
