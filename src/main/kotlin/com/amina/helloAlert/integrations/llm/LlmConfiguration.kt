package com.amina.helloAlert.integrations.llm

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import java.security.MessageDigest
import kotlin.math.sqrt

/**
 * Beans used when no provider is configured (`helloalert.llm.provider=none`, the default).
 * Each provider adapter registers its beans with
 * `@ConditionalOnProperty(prefix = "helloalert.llm", name = ["provider"], havingValue = "<provider>")`.
 */
@Configuration
@ConditionalOnProperty(prefix = "helloalert.llm", name = ["provider"], havingValue = "none", matchIfMissing = true)
class NoLlmProviderConfiguration {
    @Bean
    fun disabledChatModel(): ChatModel = DisabledChatModel()

    @Bean
    fun hashingEmbeddingModel(): EmbeddingModel = HashingEmbeddingModel()
}

/** Chat is unavailable until an administrator configures a provider; AI features must degrade gracefully. */
class DisabledChatModel : ChatModel {
    override val modelId = "none"

    override fun complete(request: ChatRequest): ChatResult =
        throw LlmUnavailable("No LLM provider is configured. Set helloalert.llm.provider to enable AI features.")
}

/**
 * Deterministic, local, dependency-free embeddings (feature hashing of word tokens).
 * Good enough for tests and offline development; lexical, not semantic.
 */
class HashingEmbeddingModel(
    override val dimensions: Int = 1536,
) : EmbeddingModel {
    override val modelId = "local:hashing-$dimensions"

    override fun embed(texts: List<String>): List<FloatArray> = texts.map(::embedOne)

    private fun embedOne(text: String): FloatArray {
        val vector = FloatArray(dimensions)
        TOKEN
            .findAll(text.lowercase())
            .map { it.value }
            .forEach { token ->
                val digest = MessageDigest.getInstance("SHA-256").digest(token.toByteArray())
                val index =
                    ((digest[0].toInt() and 0xff) shl 16 or (digest[1].toInt() and 0xff shl 8) or (digest[2].toInt() and 0xff)) % dimensions
                vector[index] += if (digest[3] >= 0) 1f else -1f
            }
        val norm = sqrt(vector.sumOf { (it * it).toDouble() }).toFloat()
        if (norm > 0f) vector.indices.forEach { vector[it] /= norm }
        return vector
    }

    private companion object {
        val TOKEN = Regex("[\\p{L}\\p{N}_./-]+")
    }
}
