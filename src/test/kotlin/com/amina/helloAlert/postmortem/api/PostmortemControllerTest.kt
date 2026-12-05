package com.amina.helloAlert.postmortem.api

import com.amina.helloAlert.identity.application.TeamRole
import com.amina.helloAlert.postmortem.application.PostmortemDrafting
import com.amina.helloAlert.postmortem.infrastructure.JooqRegenerationQueue
import com.amina.helloAlert.support.IntegrationTest
import com.amina.helloAlert.support.TestFixtures
import com.amina.helloAlert.support.TestHttp
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.web.server.LocalServerPort
import java.net.http.HttpResponse
import java.time.Instant
import java.util.UUID

@IntegrationTest
class PostmortemControllerTest {
    @LocalServerPort
    private var port: Int = 0

    @Autowired
    private lateinit var fixtures: TestFixtures

    @Autowired
    private lateinit var queue: JooqRegenerationQueue

    @Autowired
    private lateinit var drafting: PostmortemDrafting

    private val http by lazy { TestHttp(port) }

    private fun assertCode(
        status: Int,
        code: String,
        response: HttpResponse<String>,
    ) {
        assertEquals(status, response.statusCode(), response.body())
        assertTrue(response.body().contains("\"code\":\"$code\""), response.body())
    }

    private fun idOf(body: String) = Regex(""""id":"([^"]+)"""").find(body)!!.groupValues[1]

    private fun versionOf(body: String) = Regex(""""version":(\d+)""").find(body)!!.groupValues[1].toLong()

    private inner class Team {
        val owner = fixtures.user(fullName = "Olive Owner")
        val id = fixtures.team(owner = owner)
        val responder = fixtures.user(fullName = "Rita Responder").also { fixtures.member(id, it, TeamRole.RESPONDER) }
        val outsider = fixtures.user(fullName = "Oscar Outsider")
        val serviceId: String =
            idOf(http.post("/api/v1/teams/$id/services", """{"name":"Svc ${UUID.randomUUID()}"}""", owner.credentials).body())

        /** An incident opened (and so commanded) by the responder. */
        fun incident(): String {
            val alert =
                idOf(
                    http
                        .post(
                            "/api/v1/alerts",
                            """{"title":"Checkout down","description":"502s","serviceId":"$serviceId","severity":1}""",
                            responder.credentials,
                        ).body(),
                )
            val created = http.post("/api/v1/incidents", """{"alertIds":["$alert"],"title":"Checkout outage"}""", responder.credentials)
            assertEquals(201, created.statusCode(), created.body())
            return idOf(created.body())
        }
    }

    @Test
    fun `incident activity creates a draft, marks it dirty and members read it`() {
        val team = Team()
        val incident = team.incident()
        http.post("/api/v1/incidents/$incident/notes", """{"text":"Rolled back to v41"}""", team.responder.credentials)

        val claimed = queue.claimDue(Instant.now().plusSeconds(3_600), Instant.now().plusSeconds(3_660), 1_000)
        assertTrue(claimed.any { it.incidentId.toString() == incident }, "the incident was marked dirty")
        // No LLM is configured in tests: a run keeps the deterministic timeline and flags the AI as unavailable.
        drafting.regenerate(UUID.fromString(incident))

        val draft = http.get("/api/v1/incidents/$incident/postmortem", team.owner.credentials)
        assertEquals(200, draft.statusCode(), draft.body())
        val body = draft.body()
        assertTrue(body.contains(""""title":"INC-1: Checkout outage","status":"DRAFT""""), body)
        assertTrue(body.contains(""""key":"timeline","title":"Timeline","content":"- """), body)
        assertTrue(body.contains("Rolled back to v41 (Rita Responder)"), body)
        assertTrue(body.contains(""""aiUnavailable":true"""), body)
        assertTrue(body.contains(""""nextStep":"RESPONDER""""), body)
        assertCode(403, "NOT_A_TEAM_MEMBER", http.get("/api/v1/incidents/$incident/postmortem", team.outsider.credentials))
        assertCode(404, "INCIDENT_NOT_FOUND", http.get("/api/v1/incidents/${UUID.randomUUID()}/postmortem", team.owner.credentials))
    }

    @Test
    fun `members edit sections with optimistic concurrency`() {
        val team = Team()
        val incident = team.incident()
        val version = versionOf(http.get("/api/v1/incidents/$incident/postmortem", team.responder.credentials).body())

        val edited =
            http.put(
                "/api/v1/incidents/$incident/postmortem/sections/rootCause",
                """{"version":$version,"content":"Expired certificate"}""",
                team.responder.credentials,
            )
        assertEquals(200, edited.statusCode(), edited.body())
        assertTrue(
            edited.body().contains(
                """"key":"rootCause","title":"Root cause","content":"Expired certificate","items":[],"source":"HUMAN"""",
            ),
        )

        val stale =
            http.put(
                "/api/v1/incidents/$incident/postmortem/sections/rootCause",
                """{"version":$version,"content":"Other"}""",
                team.owner.credentials,
            )
        assertCode(409, "POSTMORTEM_VERSION_CONFLICT", stale)
        val followUps =
            http.put(
                "/api/v1/incidents/$incident/postmortem/sections/followUps",
                """{"version":${versionOf(edited.body())},"items":[{"text":"Automate renewal","ownerId":"${team.responder.id}"}]}""",
                team.owner.credentials,
            )
        assertEquals(200, followUps.statusCode(), followUps.body())
        assertTrue(followUps.body().contains("""{"text":"Automate renewal","ownerId":"${team.responder.id}"}"""), followUps.body())
        assertCode(
            400,
            "UNKNOWN_POSTMORTEM_SECTION",
            http.put("/api/v1/incidents/$incident/postmortem/sections/nope", """{"version":1,"content":"x"}""", team.owner.credentials),
        )
    }

    @Test
    fun `a responder then the owner approve it, which locks, records, indexes and lists it`() {
        val team = Team()
        val incident = team.incident()
        val version = versionOf(http.get("/api/v1/incidents/$incident/postmortem", team.responder.credentials).body())
        http.put(
            "/api/v1/incidents/$incident/postmortem/sections/rootCause",
            """{"version":$version,"content":"Zanzibar certificate expired"}""",
            team.responder.credentials,
        )
        val current = version + 1

        assertCode(
            409,
            "RESPONDER_APPROVAL_REQUIRED",
            http.post("/api/v1/incidents/$incident/postmortem/approvals", """{"version":$current}""", team.owner.credentials),
        )
        assertCode(
            409,
            "POSTMORTEM_VERSION_CONFLICT",
            http.post("/api/v1/incidents/$incident/postmortem/approvals", """{"version":$version}""", team.responder.credentials),
        )
        val first = http.post("/api/v1/incidents/$incident/postmortem/approvals", """{"version":$current}""", team.responder.credentials)
        assertEquals(200, first.statusCode(), first.body())
        assertTrue(first.body().contains(""""nextStep":"OWNER""""), first.body())
        assertCode(
            409,
            "DUPLICATE_APPROVER",
            http.post("/api/v1/incidents/$incident/postmortem/approvals", """{"version":$current}""", team.responder.credentials),
        )

        val second = http.post("/api/v1/incidents/$incident/postmortem/approvals", """{"version":$current}""", team.owner.credentials)

        assertEquals(200, second.statusCode(), second.body())
        assertTrue(second.body().contains(""""status":"APPROVED""""), second.body())
        assertTrue(second.body().contains(""""fullName":"Rita Responder","step":"RESPONDER""""), second.body())
        assertCode(
            409,
            "POSTMORTEM_LOCKED",
            http.put(
                "/api/v1/incidents/$incident/postmortem/sections/summary",
                """{"version":$current,"content":"x"}""",
                team.owner.credentials,
            ),
        )
        val timeline = http.get("/api/v1/incidents/$incident/timeline", team.owner.credentials).body()
        assertTrue(timeline.contains(""""type":"POSTMORTEM_APPROVED""""), timeline)
        val hits =
            http
                .post(
                    "/api/v1/teams/${team.id}/knowledge/search",
                    """{"query":"Zanzibar certificate"}""",
                    team.owner.credentials,
                ).body()
        assertTrue(hits.contains(""""sourceType":"POSTMORTEM""""), hits)

        val markdown = http.get("/api/v1/incidents/$incident/postmortem.md", team.responder.credentials)
        assertEquals(200, markdown.statusCode(), markdown.body())
        assertTrue(
            markdown
                .headers()
                .firstValue("Content-Type")
                .get()
                .startsWith("text/markdown"),
        )
        assertTrue(markdown.body().startsWith("# INC-1: Checkout outage"), markdown.body())
        assertTrue(markdown.body().contains("## Root cause\n\nZanzibar certificate expired"), markdown.body())

        val approved = http.get("/api/v1/postmortems?status=APPROVED", team.owner.credentials).body()
        assertTrue(approved.contains(""""incidentId":"$incident""""), approved)
        assertTrue(http.get("/api/v1/postmortems?status=DRAFT", team.owner.credentials).body().let { !it.contains(incident) })
        assertEquals("[]", http.get("/api/v1/postmortems", team.outsider.credentials).body())
    }
}
