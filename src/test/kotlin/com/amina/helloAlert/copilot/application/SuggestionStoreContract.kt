package com.amina.helloAlert.copilot.application

import com.amina.helloAlert.copilot.domain.Confidence
import com.amina.helloAlert.copilot.domain.FallbackReason
import com.amina.helloAlert.copilot.domain.StepOutcome
import com.amina.helloAlert.copilot.domain.SuggestionMode
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.Instant
import java.util.UUID

/** Shared behavioural contract for every [SuggestionStore] implementation. */
abstract class SuggestionStoreContract {
    protected abstract val store: SuggestionStore

    /** An existing incident of [givenTeam]. */
    protected abstract fun givenIncident(teamId: UUID): UUID

    protected abstract fun givenTeam(): UUID

    protected abstract fun givenUser(): UUID

    private val at = Instant.parse("2026-12-04T10:00:00Z")

    private fun step(
        position: Int,
        commandId: String? = "s2.c1",
    ) = SuggestedStep(
        id = UUID.randomUUID(),
        position = position,
        playbookId = UUID.randomUUID(),
        playbookTitle = "Checkout runbook",
        sectionId = "s2",
        sectionHeading = "Restart the API",
        commandId = commandId,
        language = commandId?.let { "bash" },
        command = commandId?.let { "kubectl -n payments rollout restart deploy/{{ deployment }}" },
        placeholderValues = if (commandId == null) emptyMap() else mapOf("namespace" to "payments"),
        unfilledPlaceholders = if (commandId == null) emptyList() else listOf("deployment"),
        rationale = "Pool exhausted",
        confidence = Confidence.MEDIUM,
        expectedOutcome = if (commandId == null) null else "Pods restart",
        unknowns = listOf("deployment"),
    )

    private fun set(
        incidentId: UUID,
        teamId: UUID,
        createdBy: UUID,
        createdAt: Instant = at,
        steps: List<SuggestedStep> = listOf(step(1), step(2, commandId = null)),
        mode: SuggestionMode = SuggestionMode.AI,
    ) = SuggestionSet(
        UUID.randomUUID(),
        incidentId,
        teamId,
        mode,
        if (mode == SuggestionMode.FALLBACK) FallbackReason.LLM_UNAVAILABLE else null,
        if (mode == SuggestionMode.AI) "openai:gpt" else null,
        createdBy,
        createdAt,
        steps,
    )

    @Test
    fun `stores sets with their steps and lists them newest first`() {
        val team = givenTeam()
        val incident = givenIncident(team)
        val user = givenUser()
        val older = set(incident, team, user)
        val newer = set(incident, team, user, at.plusSeconds(60), steps = emptyList(), mode = SuggestionMode.FALLBACK)
        store.insert(older)
        store.insert(newer)
        store.insert(set(givenIncident(team), team, user))

        assertEquals(listOf(newer, older), store.listForIncident(incident, 10))
        assertEquals(listOf(newer), store.listForIncident(incident, 1))
        assertEquals(emptyList<SuggestionSet>(), store.listForIncident(UUID.randomUUID(), 10))
    }

    @Test
    fun `finds a step with its set and incident`() {
        val team = givenTeam()
        val incident = givenIncident(team)
        val saved = set(incident, team, givenUser())
        store.insert(saved)

        assertEquals(StepLocation(saved.id, incident, saved.steps[1]), store.findStep(saved.steps[1].id))
        assertNull(store.findStep(UUID.randomUUID()))
    }

    @Test
    fun `records an outcome once`() {
        val team = givenTeam()
        val incident = givenIncident(team)
        val user = givenUser()
        val saved = set(incident, team, user)
        store.insert(saved)
        val failed = RecordedOutcome(StepOutcome.FAILED, "Timed out", "error: deadline exceeded\n", user, at.plusSeconds(5))

        assertTrue(store.recordOutcome(saved.steps[0].id, failed))
        assertFalse(store.recordOutcome(saved.steps[0].id, failed.copy(outcome = StepOutcome.RAN)))
        assertFalse(store.recordOutcome(UUID.randomUUID(), failed))

        assertEquals(failed, store.findStep(saved.steps[0].id)!!.step.outcome)
        assertEquals(
            listOf(failed, null),
            store
                .listForIncident(incident, 10)
                .single()
                .steps
                .map { it.outcome },
        )
        val skipped = RecordedOutcome(StepOutcome.SKIPPED, null, null, user, at)
        assertTrue(store.recordOutcome(saved.steps[1].id, skipped))
        assertEquals(skipped, store.findStep(saved.steps[1].id)!!.step.outcome)
    }
}
