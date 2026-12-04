package com.amina.helloAlert.integrations.openai

import com.amina.helloAlert.integrations.llm.ChatModel
import com.amina.helloAlert.integrations.llm.EmbeddingModel
import org.springframework.beans.factory.annotation.Value
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.boot.context.properties.ConfigurationProperties
import org.springframework.boot.context.properties.EnableConfigurationProperties
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import java.time.Duration

/** `helloalert.llm.openai.*`. The API key comes from the environment (`OPENAI_API_KEY`); never log it. */
@ConfigurationProperties(prefix = "helloalert.llm.openai")
data class OpenAiProperties(
    val apiKey: String = "",
    val baseUrl: String = "https://api.openai.com/v1",
    val chatModel: String = "gpt-5-mini",
    val embeddingModel: String = "text-embedding-3-small",
    /** Must match the `vector(1536)` columns of the knowledge index. */
    val embeddingDimensions: Int = 1536,
    val timeout: Duration = Duration.ofSeconds(60),
    /** Extra attempts after a timeout, HTTP 429 or 5xx. */
    val maxRetries: Int = 2,
    val retryBackoff: Duration = Duration.ofMillis(500),
    val embeddingBatchSize: Int = 100,
) {
    override fun toString() = "OpenAiProperties(baseUrl=$baseUrl, chatModel=$chatModel, embeddingModel=$embeddingModel)"
}

/**
 * OpenAI provider (`helloalert.llm.provider=openai`). OpenAI is an external provider, so startup fails
 * unless the administrator sets `helloalert.llm.external-data-sharing-acknowledged=true`, accepting that
 * incident and knowledge text is sent to it.
 */
@Configuration
@ConditionalOnProperty(prefix = "helloalert.llm", name = ["provider"], havingValue = "openai")
@EnableConfigurationProperties(OpenAiProperties::class)
class OpenAiConfiguration {
    @Bean
    fun openAiClient(
        properties: OpenAiProperties,
        @Value("\${helloalert.llm.external-data-sharing-acknowledged:false}") acknowledged: Boolean,
    ): OpenAiClient {
        check(acknowledged) {
            "helloalert.llm.provider=openai sends incident and playbook text to OpenAI. " +
                "Set helloalert.llm.external-data-sharing-acknowledged=true to confirm this is allowed."
        }
        check(properties.apiKey.isNotBlank()) { "helloalert.llm.openai.api-key (env OPENAI_API_KEY) is required for the OpenAI provider" }
        return OpenAiClient(properties)
    }

    @Bean
    fun openAiChatModel(
        client: OpenAiClient,
        properties: OpenAiProperties,
    ): ChatModel = OpenAiChatModel(client, properties)

    @Bean
    fun openAiEmbeddingModel(
        client: OpenAiClient,
        properties: OpenAiProperties,
    ): EmbeddingModel = OpenAiEmbeddingModel(client, properties)
}
