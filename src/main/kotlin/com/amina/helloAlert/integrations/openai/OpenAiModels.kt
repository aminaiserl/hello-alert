package com.amina.helloAlert.integrations.openai

import com.amina.helloAlert.integrations.llm.ChatMessage
import com.amina.helloAlert.integrations.llm.ChatModel
import com.amina.helloAlert.integrations.llm.ChatRequest
import com.amina.helloAlert.integrations.llm.ChatResult
import com.amina.helloAlert.integrations.llm.EmbeddingModel
import com.amina.helloAlert.integrations.llm.LlmUnavailable
import org.slf4j.LoggerFactory
import org.springframework.http.HttpHeaders
import org.springframework.http.MediaType
import org.springframework.http.client.JdkClientHttpRequestFactory
import org.springframework.web.client.RestClient
import org.springframework.web.client.RestClientException
import tools.jackson.core.JacksonException
import tools.jackson.databind.JsonNode
import tools.jackson.databind.json.JsonMapper
import tools.jackson.databind.node.ObjectNode
import java.net.http.HttpClient

/**
 * Minimal JSON-over-HTTP client for the OpenAI REST API (Spring [RestClient], no SDK) with a timeout and a
 * bounded retry on timeouts, HTTP 429 and 5xx. Failures become [LlmUnavailable]; messages carry the status
 * only, never the key or request/response text.
 */
class OpenAiClient(
    private val properties: OpenAiProperties,
) {
    private val log = LoggerFactory.getLogger(javaClass)
    val json: JsonMapper = JsonMapper.builder().build()
    private val restClient =
        RestClient
            .builder()
            .baseUrl(properties.baseUrl.trimEnd('/'))
            .requestFactory(
                JdkClientHttpRequestFactory(
                    HttpClient
                        .newBuilder()
                        .version(HttpClient.Version.HTTP_1_1)
                        .connectTimeout(properties.timeout)
                        .build(),
                ).apply { setReadTimeout(properties.timeout) },
            ).defaultHeader(HttpHeaders.AUTHORIZATION, "Bearer ${properties.apiKey}")
            .build()

    fun post(
        path: String,
        body: JsonNode,
    ): JsonNode {
        val payload = json.writeValueAsString(body)
        var attempt = 0
        while (true) {
            attempt++
            val failure =
                try {
                    val (status, text) = send(path, payload)
                    if (status in 200..299) return parse(path, text)
                    val retryable = status == 408 || status == 429 || status >= 500
                    if (!retryable) throw LlmUnavailable("OpenAI request to $path failed with HTTP $status")
                    "HTTP $status"
                } catch (exception: RestClientException) {
                    exception.javaClass.simpleName
                }
            log.warn("OpenAI request to {} failed ({}), attempt {} of {}", path, failure, attempt, properties.maxRetries + 1)
            if (attempt > properties.maxRetries) throw LlmUnavailable("OpenAI request to $path failed ($failure)")
            if (!properties.retryBackoff.isZero) Thread.sleep(properties.retryBackoff.toMillis() * attempt)
        }
    }

    private fun send(
        path: String,
        payload: String,
    ): Pair<Int, String> =
        restClient
            .post()
            .uri(path)
            .contentType(MediaType.APPLICATION_JSON)
            .accept(MediaType.APPLICATION_JSON)
            .body(payload)
            .exchange { _, response -> response.statusCode.value() to response.body.readAllBytes().decodeToString() }

    private fun parse(
        path: String,
        text: String,
    ): JsonNode =
        try {
            json.readTree(text)
        } catch (exception: JacksonException) {
            throw LlmUnavailable("OpenAI returned an unreadable response for $path", exception)
        }
}

/** [ChatModel] over the Chat Completions API, using strict JSON-schema structured outputs when requested. */
class OpenAiChatModel(
    private val client: OpenAiClient,
    private val properties: OpenAiProperties,
) : ChatModel {
    override val modelId = "openai:${properties.chatModel}"

    override fun complete(request: ChatRequest): ChatResult {
        val json = client.json
        val body: ObjectNode = json.createObjectNode()
        body.put("model", properties.chatModel)
        body.put("max_completion_tokens", request.maxOutputTokens)
        val messages = body.putArray("messages")
        messages.addObject().put("role", "system").put("content", request.system)
        request.messages.forEach { message ->
            val role = if (message.role == ChatMessage.Role.USER) "user" else "assistant"
            messages.addObject().put("role", role).put("content", message.content)
        }
        request.responseSchema?.let { schema ->
            val format = body.putObject("response_format").put("type", "json_schema")
            format
                .putObject("json_schema")
                .put("name", schema.name)
                .put("strict", true)
                .set("schema", parseSchema(schema.jsonSchema))
        }

        val response = client.post("/chat/completions", body)
        val message = response.path("choices").path(0).path("message")
        val refusal = message.path("refusal")
        if (refusal.isString && refusal.asString().isNotEmpty()) throw LlmUnavailable("The model refused the ${request.purpose} request")
        val content = message.path("content")
        if (!content.isString || content.asString().isEmpty()) throw LlmUnavailable("The model returned no content for ${request.purpose}")
        val usage = response.path("usage")
        return ChatResult(
            content = content.asString(),
            modelId = modelId,
            inputTokens = usage.path("prompt_tokens").takeIf { it.isNumber }?.asInt(),
            outputTokens = usage.path("completion_tokens").takeIf { it.isNumber }?.asInt(),
        )
    }

    private fun parseSchema(schema: String): JsonNode =
        try {
            client.json.readTree(schema)
        } catch (exception: JacksonException) {
            throw IllegalArgumentException("ResponseSchema.jsonSchema is not valid JSON", exception)
        }
}

/** [EmbeddingModel] over the Embeddings API, sending inputs in batches. */
class OpenAiEmbeddingModel(
    private val client: OpenAiClient,
    private val properties: OpenAiProperties,
) : EmbeddingModel {
    override val modelId = "openai:${properties.embeddingModel}"
    override val dimensions = properties.embeddingDimensions

    override fun embed(texts: List<String>): List<FloatArray> =
        texts.chunked(properties.embeddingBatchSize.coerceAtLeast(1)).flatMap(::embedBatch)

    private fun embedBatch(batch: List<String>): List<FloatArray> {
        val body = client.json.createObjectNode().put("model", properties.embeddingModel)
        if (properties.embeddingModel.startsWith("text-embedding-3")) body.put("dimensions", dimensions)
        val input = body.putArray("input")
        batch.forEach(input::add)

        val data = client.post("/embeddings", body).path("data")
        val vectors = arrayOfNulls<FloatArray>(batch.size)
        for (i in 0 until data.size()) {
            val item = data[i]
            val index = item.path("index").asInt(-1)
            val embedding = item.path("embedding")
            if (index !in batch.indices || !embedding.isArray) throw LlmUnavailable("OpenAI returned a malformed embedding")
            vectors[index] = FloatArray(embedding.size()) { embedding[it].asDouble().toFloat() }
        }
        if (vectors.any { it == null }) throw LlmUnavailable("OpenAI returned ${data.size()} embeddings for ${batch.size} inputs")
        return vectors.map { it!! }
    }
}
