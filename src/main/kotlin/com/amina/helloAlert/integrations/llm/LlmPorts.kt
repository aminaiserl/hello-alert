package com.amina.helloAlert.integrations.llm

import com.amina.helloAlert.shared.api.DependencyUnavailable

/**
 * Provider-neutral LLM SPI. Exactly one [ChatModel] and one [EmbeddingModel] bean exist per instance,
 * selected by `helloalert.llm.provider` (`none` | `openai`). Application code depends only on these
 * interfaces; tests use [ScriptedChatModel]-style fakes, never a live provider.
 *
 * Rules (see docs/ARCHITECTURE_AND_STANDARDS.md "AI and RAG Rules"):
 *  - Treat output as untrusted: when [ChatRequest.responseSchema] is set, callers must still validate the JSON.
 *  - Source documents and incident text go in user messages as data, never in the system prompt.
 *  - Implementations enforce timeouts and throw [LlmUnavailable] on transport/provider failure.
 */
interface ChatModel {
    /** Stable identifier recorded with generated artifacts, e.g. `openai:gpt-5.2`. */
    val modelId: String

    fun complete(request: ChatRequest): ChatResult
}

data class ChatRequest(
    val system: String,
    val messages: List<ChatMessage>,
    /** If set, the provider is asked for JSON conforming to this JSON Schema (strict structured output). */
    val responseSchema: ResponseSchema? = null,
    val maxOutputTokens: Int = 2_000,
    /** Short label for metrics/logs, e.g. `copilot.suggest-steps`. Never put user content here. */
    val purpose: String,
)

data class ChatMessage(
    val role: Role,
    val content: String,
) {
    enum class Role { USER, ASSISTANT }
}

data class ResponseSchema(
    val name: String,
    /** JSON Schema as a JSON string. */
    val jsonSchema: String,
)

data class ChatResult(
    val content: String,
    val modelId: String,
    val inputTokens: Int?,
    val outputTokens: Int?,
)

interface EmbeddingModel {
    val modelId: String

    /** Vector length; pgvector columns must match it. */
    val dimensions: Int

    /** Returns one vector per input, in input order. */
    fun embed(texts: List<String>): List<FloatArray>
}

class LlmUnavailable(
    message: String,
    cause: Throwable? = null,
) : DependencyUnavailable("LLM_UNAVAILABLE", message) {
    init {
        cause?.let { initCause(it) }
    }
}
