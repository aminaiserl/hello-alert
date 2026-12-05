package com.amina.helloAlert.copilot.infrastructure

import com.amina.helloAlert.copilot.application.CopilotTransactions
import com.amina.helloAlert.copilot.application.RecordedOutcome
import com.amina.helloAlert.copilot.application.StepLocation
import com.amina.helloAlert.copilot.application.SuggestionSet
import com.amina.helloAlert.copilot.application.SuggestionStore
import java.util.UUID

/** In-memory [SuggestionStore] for fast unit tests. */
class InMemorySuggestionStore : SuggestionStore {
    private val sets = mutableListOf<SuggestionSet>()

    override fun insert(set: SuggestionSet): Unit = synchronized(this) { sets += set }

    override fun listForIncident(
        incidentId: UUID,
        limit: Int,
    ): List<SuggestionSet> =
        synchronized(this) {
            sets
                .withIndex()
                .filter { it.value.incidentId == incidentId }
                .sortedWith(compareByDescending<IndexedValue<SuggestionSet>> { it.value.createdAt }.thenByDescending { it.index })
                .map { it.value }
                .take(limit)
        }

    override fun findStep(stepId: UUID): StepLocation? =
        synchronized(this) {
            sets.firstNotNullOfOrNull { set -> set.steps.firstOrNull { it.id == stepId }?.let { StepLocation(set.id, set.incidentId, it) } }
        }

    override fun recordOutcome(
        stepId: UUID,
        outcome: RecordedOutcome,
    ): Boolean =
        synchronized(this) {
            val index = sets.indexOfFirst { set -> set.steps.any { it.id == stepId } }
            if (index < 0) return false
            val set = sets[index]
            if (set.steps.first { it.id == stepId }.outcome != null) return false
            sets[index] = set.copy(steps = set.steps.map { if (it.id == stepId) it.copy(outcome = outcome) else it })
            true
        }
}

/** Runs blocks directly; for in-memory adapters, which have no rollback. */
class DirectCopilotTransactions : CopilotTransactions {
    override fun <T> run(block: () -> T): T = block()
}
