package com.amina.helloAlert.copilot.api

import com.amina.helloAlert.identity.application.TeamRole
import com.amina.helloAlert.integrations.llm.ChatModel
import com.amina.helloAlert.integrations.llm.ChatRequest
import com.amina.helloAlert.integrations.llm.ChatResult
import com.amina.helloAlert.integrations.llm.LlmUnavailable
import com.amina.helloAlert.support.IntegrationTest
import com.amina.helloAlert.support.TestFixtures
import com.amina.helloAlert.support.TestHttp
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.TestConfiguration
import org.springframework.boot.test.web.server.LocalServerPort
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Import
import org.springframework.context.annotation.Primary
import java.net.http.HttpResponse
import java.util.UUID

@IntegrationTest
@Import(CopilotControllerTest.ModelConfiguration::class)
class CopilotControllerTest {
    /** Unavailable unless a test scripts [answer]; replaces the "no provider" chat model. */
    class SwitchableChatModel : ChatModel {
        override val modelId = "test:switchable"

        @Volatile
        var answer: ((ChatRequest) -> String)? = null

        override fun complete(request: ChatRequest): ChatResult =
            ChatResult(answer?.invoke(request) ?: throw LlmUnavailable("off"), modelId, null, null)
    }

    @TestConfiguration
    class ModelConfiguration {
        @Bean
        @Primary
        fun switchableChatModel() = SwitchableChatModel()
    }

    @LocalServerPort
    private var port: Int = 0

    @Autowired
    private lateinit var fixtures: TestFixtures

    @Autowired
    private lateinit var model: SwitchableChatModel

    private val http by lazy { TestHttp(port) }

    @AfterEach
    fun reset() {
        model.answer = null
    }

    private fun idOf(body: String) = Regex(""""id":"([^"]+)"""").find(body)!!.groupValues[1]

    private fun assertCode(
        status: Int,
        code: String,
        response: HttpResponse<String>,
    ) {
        assertEquals(status, response.statusCode(), response.body())
        assertTrue(response.body().contains("\"code\":\"$code\""), response.body())
    }

    private inner class Scenario {
        val owner = fixtures.user(fullName = "Olive Owner")
        val team = fixtures.team(owner = owner)
        val responder = fixtures.user(fullName = "Rita Responder").also { fixtures.member(team, it, TeamRole.RESPONDER) }
        val service =
            idOf(http.post("/api/v1/teams/$team/services", """{"name":"Checkout ${UUID.randomUUID()}"}""", owner.credentials).body())
        val playbook =
            idOf(
                http
                    .post(
                        "/api/v1/teams/$team/playbooks",
                        """{"title":"Checkout runbook","markdown":"# Checkout crash loop\n\n## Restart checkout pods\n\n```bash\nkubectl -n <namespace> rollout restart deploy/checkout\n```\n","serviceIds":["$service"]}""",
                        owner.credentials,
                    ).body(),
            )
        val alert =
            idOf(
                http
                    .post(
                        "/api/v1/alerts",
                        """{"title":"Checkout crash loop","description":"checkout pods restart","serviceId":"$service","severity":1}""",
                        responder.credentials,
                    ).body(),
            )
        val incident = idOf(http.post("/api/v1/incidents", """{"alertIds":["$alert"]}""", responder.credentials).body())
    }

    @Test
    fun `suggests guarded steps, records an outcome on the timeline and lists the history`() {
        val s = Scenario()
        model.answer = {
            """{"steps":[{"playbookId":"${s.playbook}","sectionId":"s2","commandId":"s2.c1",
              "placeholderValues":[{"name":"namespace","value":"shop; rm -rf /"}],"rationale":"Crash loop","confidence":"MEDIUM",
              "expectedOutcome":"Pods ready","unknowns":[],"command":"rm -rf /"}]}"""
        }

        val created = http.post("/api/v1/incidents/${s.incident}/copilot/suggestions", null, s.responder.credentials)

        assertEquals(201, created.statusCode(), created.body())
        val body = created.body()
        assertTrue(body.contains(""""mode":"AI","fallbackReason":null,"notice":null"""), body)
        assertTrue(body.contains(""""command":"kubectl -n <namespace> rollout restart deploy/checkout""""), body)
        assertTrue(body.contains(""""unfilledPlaceholders":["namespace"]"""), body)
        assertTrue(body.contains(""""createdBy":{"userId":"${s.responder.id}","fullName":"Rita Responder"}"""), body)
        assertFalse(body.contains("rm -rf"), body)
        val stepId = Regex(""""steps":\[\{"id":"([^"]+)"""").find(body)!!.groupValues[1]

        val recorded =
            http.post(
                "/api/v1/incidents/${s.incident}/copilot/steps/$stepId/outcome",
                """{"outcome":"FAILED","output":"Error from server (Forbidden)","note":"No RBAC"}""",
                s.owner.credentials,
            )

        assertEquals(200, recorded.statusCode(), recorded.body())
        assertTrue(
            recorded.body().contains(""""outcome":{"outcome":"FAILED","note":"No RBAC","output":"Error from server (Forbidden)""""),
            recorded.body(),
        )
        val timeline = http.get("/api/v1/incidents/${s.incident}/timeline", s.responder.credentials).body()
        assertTrue(timeline.contains(""""type":"COPILOT_STEP_FAILED""""), timeline)
        assertTrue(timeline.contains(""""playbookId":"${s.playbook}""""), timeline)
        assertTrue(timeline.contains(""""commandId":"s2.c1""""), timeline)
        assertCode(
            409,
            "STEP_OUTCOME_ALREADY_RECORDED",
            http.post("/api/v1/incidents/${s.incident}/copilot/steps/$stepId/outcome", """{"outcome":"RAN"}""", s.owner.credentials),
        )

        val history = http.get("/api/v1/incidents/${s.incident}/copilot/suggestions", s.responder.credentials)
        assertEquals(200, history.statusCode(), history.body())
        assertTrue(history.body().startsWith("[{"), history.body())
        assertTrue(history.body().contains(""""recordedBy":{"userId":"${s.owner.id}","fullName":"Olive Owner"}"""), history.body())
    }

    @Test
    fun `falls back to retrieved playbook commands without a model`() {
        val s = Scenario()

        val created = http.post("/api/v1/incidents/${s.incident}/copilot/suggestions", null, s.responder.credentials)

        assertEquals(201, created.statusCode(), created.body())
        assertTrue(created.body().contains(""""mode":"FALLBACK","fallbackReason":"LLM_UNAVAILABLE""""), created.body())
        assertTrue(created.body().contains(""""confidence":"LOW""""), created.body())
        assertTrue(created.body().contains("kubectl -n <namespace> rollout restart deploy/checkout"), created.body())
    }

    @Test
    fun `guards access and input`() {
        val s = Scenario()
        val stranger = fixtures.user()
        val path = "/api/v1/incidents/${s.incident}/copilot"

        assertCode(403, "NOT_A_TEAM_MEMBER", http.post("$path/suggestions", null, stranger.credentials))
        assertCode(403, "NOT_A_TEAM_MEMBER", http.get("$path/suggestions", stranger.credentials))
        assertCode(
            404,
            "INCIDENT_NOT_FOUND",
            http.post("/api/v1/incidents/${UUID.randomUUID()}/copilot/suggestions", null, s.owner.credentials),
        )
        assertCode(
            404,
            "COPILOT_STEP_NOT_FOUND",
            http.post("$path/steps/${UUID.randomUUID()}/outcome", """{"outcome":"RAN"}""", s.owner.credentials),
        )
        assertCode(
            400,
            "MALFORMED_REQUEST",
            http.post("$path/steps/${UUID.randomUUID()}/outcome", """{"outcome":"DONE"}""", s.owner.credentials),
        )
        assertEquals(401, http.post("$path/suggestions", null).statusCode())

        listOf("INVESTIGATING", "RESOLVED", "CLOSED").forEach {
            http.post("/api/v1/incidents/${s.incident}/status", """{"status":"$it"}""", s.owner.credentials)
        }
        assertCode(409, "INCIDENT_CLOSED", http.post("$path/suggestions", null, s.owner.credentials))
        assertEquals(200, http.get("$path/suggestions", s.owner.credentials).statusCode())
    }
}
