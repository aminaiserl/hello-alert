package com.amina.helloAlert.integrations.llm

import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

class HashingEmbeddingModelTest {
    private val model = HashingEmbeddingModel(dimensions = 256)

    @Test
    fun `is deterministic and sized to the configured dimensions`() {
        val (a, b) = model.embed(listOf("restart payments api", "restart payments api"))

        assertEquals(256, a.size)
        assertArrayEquals(a, b)
    }

    @Test
    fun `texts sharing words are closer than unrelated texts`() {
        val (query, related, unrelated) =
            model.embed(listOf("database connection pool exhausted", "connection pool exhausted on database", "rotate tls certificate"))

        assertTrue(cosine(query, related) > cosine(query, unrelated))
    }

    @Test
    fun `the disabled chat model reports the LLM as unavailable`() {
        assertThrows<LlmUnavailable> {
            DisabledChatModel().complete(ChatRequest(system = "s", messages = emptyList(), purpose = "test"))
        }
    }

    private fun cosine(
        a: FloatArray,
        b: FloatArray,
    ): Double = a.indices.sumOf { (a[it] * b[it]).toDouble() }
}
