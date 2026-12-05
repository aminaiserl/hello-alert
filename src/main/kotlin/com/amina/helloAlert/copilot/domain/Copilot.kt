package com.amina.helloAlert.copilot.domain

enum class Confidence { LOW, MEDIUM, HIGH }

/** How the engineer reports a suggested step. */
enum class StepOutcome { RAN, FAILED, SKIPPED }

/** AI: steps chosen by the model and checked by the guard. FALLBACK: top retrieved sections, unranked. */
enum class SuggestionMode { AI, FALLBACK }

enum class FallbackReason(
    val notice: String,
) {
    LLM_UNAVAILABLE("The AI model is unavailable, so these are the best-matching playbook sections, not AI-ranked steps."),
    INVALID_MODEL_OUTPUT("The AI model returned an unusable answer, so these are the best-matching playbook sections."),
    NO_VALID_STEPS("None of the AI-proposed steps cited a known playbook command, so these are the best-matching playbook sections."),
    NO_MATCHING_PLAYBOOKS("No playbook of this team matches the incident yet."),
}
