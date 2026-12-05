package com.amina.helloAlert.copilot.application

import com.amina.helloAlert.copilot.domain.Confidence
import tools.jackson.core.JacksonException
import tools.jackson.databind.JsonNode
import tools.jackson.databind.json.JsonMapper

/** A step as the model proposed it: untrusted, not yet checked against the playbooks. */
data class ProposedStep(
    val playbookId: String,
    val sectionId: String,
    val commandId: String?,
    /** Non-string values are kept as null so they can never be substituted. */
    val placeholderValues: Map<String, String?>,
    val rationale: String,
    val confidence: Confidence,
    val expectedOutcome: String?,
    val unknowns: List<String>,
)

class InvalidModelOutput(
    message: String,
) : RuntimeException(message)

/**
 * Defensive reader of the model's structured answer. The whole answer must be a JSON object with a `steps`
 * array (otherwise [InvalidModelOutput]); a step without string `playbookId` and `sectionId` is dropped;
 * unknown fields (e.g. a `command`) are ignored; text and lists are bounded; an unknown confidence is LOW.
 */
object CopilotModelOutput {
    const val MAX_CONTENT_LENGTH = 100_000
    const val MAX_TEXT_LENGTH = 1_000
    const val MAX_UNKNOWNS = 10
    const val MAX_STEPS_READ = 20
    private const val MAX_ID_LENGTH = 100
    private const val MAX_VALUES = 30
    private const val MAX_NAME_LENGTH = 100

    private val json: JsonMapper = JsonMapper.builder().build()

    fun parse(content: String): List<ProposedStep> {
        if (content.length > MAX_CONTENT_LENGTH) throw InvalidModelOutput("The model answer is too long")
        val root =
            try {
                json.readTree(content)
            } catch (e: JacksonException) {
                throw InvalidModelOutput("The model answer is not JSON")
            }
        val steps = root?.get("steps")
        if (root == null || !root.isObject || steps == null || !steps.isArray) {
            throw InvalidModelOutput("The model answer has no steps array")
        }
        return steps.take(MAX_STEPS_READ).mapNotNull(::step)
    }

    private fun step(node: JsonNode): ProposedStep? {
        if (!node.isObject) return null
        val playbookId = text(node, "playbookId", MAX_ID_LENGTH) ?: return null
        val sectionId = text(node, "sectionId", MAX_ID_LENGTH) ?: return null
        return ProposedStep(
            playbookId = playbookId,
            sectionId = sectionId,
            commandId = text(node, "commandId", MAX_ID_LENGTH)?.takeIf(String::isNotBlank),
            placeholderValues = values(node.get("placeholderValues")),
            rationale = text(node, "rationale", MAX_TEXT_LENGTH).orEmpty(),
            confidence =
                text(node, "confidence", MAX_ID_LENGTH)?.let { c -> Confidence.entries.firstOrNull { it.name == c } } ?: Confidence.LOW,
            expectedOutcome = text(node, "expectedOutcome", MAX_TEXT_LENGTH)?.takeIf(String::isNotBlank),
            unknowns =
                node
                    .get("unknowns")
                    ?.takeIf { it.isArray }
                    ?.filter { it.isString }
                    ?.map { it.asString().take(MAX_NAME_LENGTH) }
                    ?.filter(String::isNotBlank)
                    ?.distinct()
                    ?.take(MAX_UNKNOWNS)
                    .orEmpty(),
        )
    }

    private fun values(node: JsonNode?): Map<String, String?> {
        val pairs =
            when {
                node == null -> emptyList()
                node.isArray ->
                    node.filter { it.isObject && it.get("name")?.isString == true }.map { it.get("name").asString() to it.get("value") }
                node.isObject -> node.properties().map { it.key to it.value }
                else -> emptyList()
            }
        return pairs
            .take(MAX_VALUES)
            .filter { it.first.length <= MAX_NAME_LENGTH }
            .associate { (name, value) -> name to value?.takeIf { it.isString }?.asString() }
    }

    private fun text(
        node: JsonNode,
        field: String,
        max: Int,
    ): String? =
        node
            .get(field)
            ?.takeIf { it.isString }
            ?.asString()
            ?.take(max)
}
