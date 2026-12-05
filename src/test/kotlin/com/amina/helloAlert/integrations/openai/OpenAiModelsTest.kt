package com.amina.helloAlert.integrations.openai

import com.amina.helloAlert.integrations.llm.ChatMessage
import com.amina.helloAlert.integrations.llm.ChatRequest
import com.amina.helloAlert.integrations.llm.LlmUnavailable
import com.amina.helloAlert.integrations.llm.ResponseSchema
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import tools.jackson.databind.json.JsonMapper
import java.time.Duration

class OpenAiModelsTest {
    private val stub = StubOpenAi()
    private val json = JsonMapper.builder().build()

    // A generous timeout: only the timeout test depends on it, and it uses its own short one.
    private val properties =
        OpenAiProperties(
            apiKey = "sk-test-secret",
            baseUrl = stub.baseUrl,
            chatModel = "gpt-5-mini",
            embeddingModel = "text-embedding-3-small",
            timeout = Duration.ofSeconds(30),
            maxRetries = 2,
            retryBackoff = Duration.ZERO,
            embeddingBatchSize = 2,
        )
    private val client = OpenAiClient(properties)
    private val chat = OpenAiChatModel(client, properties)
    private val embeddings = OpenAiEmbeddingModel(client, properties)

    private val request =
        ChatRequest(
            system = "You suggest steps.",
            messages = listOf(ChatMessage(ChatMessage.Role.USER, "Incident text")),
            responseSchema = ResponseSchema("steps", """{"type":"object","properties":{"a":{"type":"string"}},"required":["a"]}"""),
            maxOutputTokens = 300,
            purpose = "test",
        )

    @AfterEach
    fun stop() = stub.close()

    @Test
    fun `sends a structured-output chat completion and returns the content`() {
        stub.reply(200, completion("""{\"a\":\"b\"}"""))

        val result = chat.complete(request)

        assertEquals("""{"a":"b"}""", result.content)
        assertEquals("openai:gpt-5-mini", result.modelId)
        assertEquals(11, result.inputTokens)
        assertEquals(7, result.outputTokens)
        assertEquals("openai:gpt-5-mini", chat.modelId)
        val sent = stub.requests.single()
        assertEquals("POST", sent.method)
        assertEquals("/v1/chat/completions", sent.path)
        assertEquals("Bearer sk-test-secret", sent.authorization)
        val body = json.readTree(sent.body)
        assertEquals("gpt-5-mini", body["model"].asString())
        assertEquals(300, body["max_completion_tokens"].asInt())
        assertEquals("system", body["messages"][0]["role"].asString())
        assertEquals("You suggest steps.", body["messages"][0]["content"].asString())
        assertEquals("user", body["messages"][1]["role"].asString())
        assertEquals("Incident text", body["messages"][1]["content"].asString())
        assertEquals("json_schema", body["response_format"]["type"].asString())
        assertEquals("steps", body["response_format"]["json_schema"]["name"].asString())
        assertTrue(body["response_format"]["json_schema"]["strict"].asBoolean())
        assertEquals("object", body["response_format"]["json_schema"]["schema"]["type"].asString())
    }

    @Test
    fun `omits the response format without a schema`() {
        stub.reply(200, completion("plain"))

        assertEquals("plain", chat.complete(request.copy(responseSchema = null)).content)

        assertFalse(json.readTree(stub.requests.single().body).has("response_format"))
    }

    @Test
    fun `retries rate limits and server errors a bounded number of times`() {
        stub.reply(429, """{"error":{"message":"slow down"}}""")
        stub.reply(503, """{"error":{"message":"busy"}}""")
        stub.reply(200, completion("ok"))

        assertEquals("ok", chat.complete(request).content)
        assertEquals(3, stub.requests.size)
    }

    @Test
    fun `gives up after the retries are used`() {
        repeat(3) { stub.reply(500, """{"error":{"message":"boom"}}""") }

        val error = assertThrows<LlmUnavailable> { chat.complete(request) }

        assertEquals(3, stub.requests.size)
        assertEquals("LLM_UNAVAILABLE", error.code)
    }

    @Test
    fun `does not retry client errors and never reveals the key`() {
        stub.reply(401, """{"error":{"message":"Incorrect API key provided: sk-test-secret"}}""")

        val error = assertThrows<LlmUnavailable> { chat.complete(request) }

        assertEquals(1, stub.requests.size)
        assertTrue(error.message!!.contains("401"), error.message)
        assertFalse(error.message!!.contains("sk-test"), error.message)
    }

    @Test
    fun `a provider that does not answer times out after the retries`() {
        // The stub never answers these, so the outcome does not depend on how fast the machine is.
        repeat(3) { stub.hang() }
        val impatient = properties.copy(timeout = Duration.ofMillis(200))
        val slowChat = OpenAiChatModel(OpenAiClient(impatient), impatient)

        val error = assertThrows<LlmUnavailable> { slowChat.complete(request) }

        assertEquals("LLM_UNAVAILABLE", error.code)
        stub.awaitRequests(3)
        assertEquals(3, stub.requests.size)
    }

    @Test
    fun `a refusal or missing content is unavailable`() {
        stub.reply(200, """{"model":"gpt-5-mini","choices":[{"message":{"role":"assistant","content":null,"refusal":"no"}}]}""")
        stub.reply(200, """{"choices":[]}""")
        stub.reply(200, "not json")

        assertThrows<LlmUnavailable> { chat.complete(request) }
        assertThrows<LlmUnavailable> { chat.complete(request) }
        assertThrows<LlmUnavailable> { chat.complete(request) }
    }

    @Test
    fun `embeds in batches and keeps input order`() {
        stub.reply(200, embeddingsResponse(1 to listOf(0.2f, 0.3f), 0 to listOf(0.1f, 0.0f)))
        stub.reply(200, embeddingsResponse(0 to listOf(0.5f, 0.5f)))

        val vectors = embeddings.embed(listOf("first", "second", "third"))

        assertArrayEquals(floatArrayOf(0.1f, 0.0f), vectors[0])
        assertArrayEquals(floatArrayOf(0.2f, 0.3f), vectors[1])
        assertArrayEquals(floatArrayOf(0.5f, 0.5f), vectors[2])
        assertEquals(2, stub.requests.size)
        val first = json.readTree(stub.requests[0].body)
        assertEquals("/v1/embeddings", stub.requests[0].path)
        assertEquals("text-embedding-3-small", first["model"].asString())
        assertEquals(1536, first["dimensions"].asInt())
        assertEquals(listOf("first", "second"), (0 until first["input"].size()).map { first["input"][it].asString() })
        assertEquals(1536, embeddings.dimensions)
        assertEquals("openai:text-embedding-3-small", embeddings.modelId)
    }

    @Test
    fun `embedding failures and mismatched responses are unavailable`() {
        stub.reply(400, """{"error":{"message":"bad"}}""")
        stub.reply(200, embeddingsResponse(0 to listOf(0.1f)))

        assertThrows<LlmUnavailable> { embeddings.embed(listOf("a")) }
        assertThrows<LlmUnavailable> { embeddings.embed(listOf("a", "b")) }
    }

    @Test
    fun `embedding nothing makes no request`() {
        assertEquals(emptyList<FloatArray>(), embeddings.embed(emptyList()))
        assertTrue(stub.requests.isEmpty())
    }

    private fun completion(content: String) =
        """
        {"id":"c1","model":"gpt-5-mini-2025-08-07",
         "choices":[{"index":0,"finish_reason":"stop","message":{"role":"assistant","content":"$content","refusal":null}}],
         "usage":{"prompt_tokens":11,"completion_tokens":7}}
        """.trimIndent()

    private fun embeddingsResponse(vararg data: Pair<Int, List<Float>>) =
        """{"data":[${data.joinToString(",") { (i, v) -> """{"index":$i,"embedding":${v.joinToString(",", "[", "]")}}""" }}]}"""
}
