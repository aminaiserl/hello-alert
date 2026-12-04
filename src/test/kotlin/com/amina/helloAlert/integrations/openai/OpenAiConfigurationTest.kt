package com.amina.helloAlert.integrations.openai

import com.amina.helloAlert.integrations.llm.ChatModel
import com.amina.helloAlert.integrations.llm.DisabledChatModel
import com.amina.helloAlert.integrations.llm.EmbeddingModel
import com.amina.helloAlert.integrations.llm.NoLlmProviderConfiguration
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertInstanceOf
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.springframework.boot.test.context.runner.ApplicationContextRunner

class OpenAiConfigurationTest {
    private val runner =
        ApplicationContextRunner().withUserConfiguration(NoLlmProviderConfiguration::class.java, OpenAiConfiguration::class.java)

    @Test
    fun `the OpenAI provider needs the administrator's data-sharing acknowledgement`() {
        runner
            .withPropertyValues("helloalert.llm.provider=openai", "helloalert.llm.openai.api-key=sk-secret")
            .run { context ->
                val failure = context.startupFailure
                assertNotNull(failure)
                assertTrue(causes(failure).any { it.contains("helloalert.llm.external-data-sharing-acknowledged=true") })
                assertFalse(causes(failure).any { it.contains("sk-secret") })
            }
    }

    @Test
    fun `the OpenAI provider needs an API key`() {
        runner
            .withPropertyValues("helloalert.llm.provider=openai", "helloalert.llm.external-data-sharing-acknowledged=true")
            .run { context ->
                assertTrue(causes(context.startupFailure).any { it.contains("helloalert.llm.openai.api-key") })
            }
    }

    @Test
    fun `an acknowledged OpenAI provider replaces the offline models`() {
        runner
            .withPropertyValues(
                "helloalert.llm.provider=openai",
                "helloalert.llm.external-data-sharing-acknowledged=true",
                "helloalert.llm.openai.api-key=sk-secret",
                "helloalert.llm.openai.chat-model=gpt-test",
            ).run { context ->
                assertNull(context.startupFailure)
                assertInstanceOf(OpenAiChatModel::class.java, context.getBean(ChatModel::class.java))
                assertInstanceOf(OpenAiEmbeddingModel::class.java, context.getBean(EmbeddingModel::class.java))
                assertTrue(context.getBean(ChatModel::class.java).modelId == "openai:gpt-test")
            }
    }

    @Test
    fun `without a provider no acknowledgement is needed`() {
        runner.run { context ->
            assertNull(context.startupFailure)
            assertInstanceOf(DisabledChatModel::class.java, context.getBean(ChatModel::class.java))
        }
    }

    private fun causes(failure: Throwable?): List<String> = generateSequence(failure) { it.cause }.mapNotNull { it.message }.toList()
}
