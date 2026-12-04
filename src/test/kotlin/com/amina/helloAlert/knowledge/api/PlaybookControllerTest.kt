package com.amina.helloAlert.knowledge.api

import com.amina.helloAlert.knowledge.application.KnowledgeIndexer
import com.amina.helloAlert.knowledge.application.KnowledgeRetriever
import com.amina.helloAlert.knowledge.application.PlaybookCatalog
import com.amina.helloAlert.knowledge.application.SourceType
import com.amina.helloAlert.support.Credentials
import com.amina.helloAlert.support.IntegrationTest
import com.amina.helloAlert.support.TestFixtures
import com.amina.helloAlert.support.TestHttp
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.web.server.LocalServerPort
import tools.jackson.databind.JsonNode
import tools.jackson.databind.json.JsonMapper
import java.net.http.HttpResponse
import java.util.UUID

@IntegrationTest
class PlaybookControllerTest {
    @LocalServerPort
    private var port: Int = 0

    @Autowired
    private lateinit var fixtures: TestFixtures

    @Autowired
    private lateinit var catalog: PlaybookCatalog

    @Autowired
    private lateinit var retriever: KnowledgeRetriever

    @Autowired
    private lateinit var indexer: KnowledgeIndexer

    private val http by lazy { TestHttp(port) }
    private val json = JsonMapper.builder().build()
    private val token = UUID.randomUUID().toString().take(8)

    private val markdown =
        """
        Owned by payments.

        # Restart the API
        ```bash
        kubectl rollout restart deploy/<deployment> -n {{namespace}}
        ```
        """.trimIndent()

    @Test
    fun `an owner creates a playbook that members read, list and search`() {
        val owner = fixtures.user()
        val team = fixtures.team(owner = owner)
        val responder = fixtures.user().also { fixtures.member(team, it) }
        val service = createService(team, "Checkout $token")

        val created = http.post("/api/v1/teams/$team/playbooks", playbookJson("Checkout API", markdown, service), owner.credentials)

        assertEquals(201, created.statusCode(), created.body())
        val body = created.tree()
        val id = body["id"].asString()
        assertEquals("Checkout API", body["title"].asString())
        assertEquals(markdown, body["markdown"].asString())
        assertEquals(listOf(service), body["serviceIds"].items().map { it.asString() })
        assertEquals(listOf("s1", "s2"), body["sections"].items().map { it["id"].asString() })
        val command = body["sections"][1]["commands"][0]
        assertEquals("s2.c1", command["id"].asString())
        assertEquals("bash", command["language"].asString())
        assertEquals(listOf("deployment", "namespace"), command["placeholders"].items().map { it.asString() })

        val read = http.get("/api/v1/playbooks/$id", responder.credentials)
        assertEquals(200, read.statusCode(), read.body())
        val list = http.get("/api/v1/teams/$team/playbooks?serviceId=$service", responder.credentials)
        assertEquals(listOf(id), list.tree().items().map { it["id"].asString() })
        assertFalse(list.body().contains("\"markdown\""), "the list omits the Markdown body")

        val search = http.post("/api/v1/teams/$team/knowledge/search", """{"query":"restart the api"}""", responder.credentials)
        assertEquals(200, search.statusCode(), search.body())
        val hit = search.tree()[0]
        assertEquals("PLAYBOOK", hit["sourceType"].asString())
        assertEquals(id, hit["sourceId"].asString())
        assertEquals("s2", hit["sectionId"].asString())
        assertEquals("Restart the API", hit["sectionHeading"].asString())
        assertEquals(
            "s2.c1",
            catalog
                .get(UUID.fromString(id))!!
                .sections[1]
                .commands[0]
                .id,
        )
    }

    @Test
    fun `an owner overwrites and archives a playbook`() {
        val owner = fixtures.user()
        val team = fixtures.team(owner = owner)
        val id = createPlaybook(team, "Old title", "# Zebra $token\nsteps")

        val updated = http.put("/api/v1/playbooks/$id", playbookJson("New title", "# Giraffe $token\nsteps"), owner.credentials)

        assertEquals(200, updated.statusCode(), updated.body())
        assertEquals("New title", updated.tree()["title"].asString())
        assertEquals(emptyList<Any>(), retriever.search(team, "zebra"))
        assertEquals("New title", retriever.search(team, "giraffe").first().sourceTitle)

        val archived = http.post("/api/v1/playbooks/$id/archive", null, owner.credentials)

        assertEquals(204, archived.statusCode(), archived.body())
        assertNull(catalog.get(UUID.fromString(id)))
        assertEquals(404, http.get("/api/v1/playbooks/$id", owner.credentials).statusCode())
        assertTrue(retriever.search(team, "giraffe").isEmpty())
    }

    @Test
    fun `responders and outsiders cannot manage playbooks`() {
        val team = fixtures.team()
        val responder = fixtures.user().also { fixtures.member(team, it) }
        val outsider = fixtures.user()
        val id = createPlaybook(team, "Guarded", markdown)

        assertError(http.post("/api/v1/teams/$team/playbooks", playbookJson("T", markdown), responder.credentials), 403, "NOT_A_TEAM_OWNER")
        assertError(http.put("/api/v1/playbooks/$id", playbookJson("T", markdown), responder.credentials), 403, "NOT_A_TEAM_OWNER")
        assertError(http.post("/api/v1/playbooks/$id/archive", null, responder.credentials), 403, "NOT_A_TEAM_OWNER")
        assertError(http.get("/api/v1/playbooks/$id", outsider.credentials), 403, "NOT_A_TEAM_MEMBER")
        assertError(http.get("/api/v1/teams/$team/playbooks", outsider.credentials), 403, "NOT_A_TEAM_MEMBER")
        assertError(http.post("/api/v1/teams/$team/knowledge/search", """{"query":"x"}""", outsider.credentials), 403, "NOT_A_TEAM_MEMBER")
        assertError(http.get("/api/v1/playbooks/${UUID.randomUUID()}", Credentials.ADMIN), 404, "PLAYBOOK_NOT_FOUND")
    }

    @Test
    fun `rejects invalid playbooks and queries`() {
        val team = fixtures.team()
        val otherTeamService = createService(fixtures.team(), "Foreign $token")

        assertError(http.post("/api/v1/teams/$team/playbooks", playbookJson(" ", markdown), Credentials.ADMIN), 400, "INVALID_PLAYBOOK")
        assertError(
            http.post("/api/v1/teams/$team/playbooks", playbookJson("Too big", "a".repeat(1_048_577)), Credentials.ADMIN),
            400,
            "INVALID_PLAYBOOK",
        )
        assertError(
            http.post("/api/v1/teams/$team/playbooks", playbookJson("Foreign tag", markdown, otherTeamService), Credentials.ADMIN),
            400,
            "INVALID_PLAYBOOK",
        )
        assertError(
            http.post("/api/v1/teams/$team/knowledge/search", """{"query":" "}""", Credentials.ADMIN),
            400,
            "INVALID_KNOWLEDGE_QUERY",
        )
        assertError(http.post("/api/v1/teams/$team/playbooks", """{"title":"x"}""", Credentials.ADMIN), 400, "MALFORMED_REQUEST")
    }

    @Test
    fun `indexed postmortems are searchable alongside playbooks and can be removed`() {
        val team = fixtures.team()
        val postmortem = UUID.randomUUID()

        indexer.index(team, SourceType.POSTMORTEM, postmortem, "Outage $token", "# Root cause\nwalrus$token overload", emptySet())

        val hits = http.post("/api/v1/teams/$team/knowledge/search", """{"query":"walrus$token","limit":3}""", Credentials.ADMIN).tree()
        assertEquals("POSTMORTEM", hits[0]["sourceType"].asString())
        assertEquals(postmortem.toString(), hits[0]["sourceId"].asString())

        indexer.remove(SourceType.POSTMORTEM, postmortem)

        assertTrue(retriever.search(team, "walrus$token").isEmpty())
    }

    private fun createPlaybook(
        team: UUID,
        title: String,
        body: String,
    ): String {
        val response = http.post("/api/v1/teams/$team/playbooks", playbookJson(title, body), Credentials.ADMIN)
        assertEquals(201, response.statusCode(), response.body())
        return response.tree()["id"].asString()
    }

    private fun createService(
        team: UUID,
        name: String,
    ): String {
        val response = http.post("/api/v1/teams/$team/services", """{"name":"$name"}""", Credentials.ADMIN)
        assertEquals(201, response.statusCode(), response.body())
        return response.tree()["id"].asString()
    }

    private fun playbookJson(
        title: String,
        markdown: String,
        vararg serviceIds: String,
    ): String = json.writeValueAsString(mapOf("title" to title, "markdown" to markdown, "serviceIds" to serviceIds.toList()))

    private fun assertError(
        response: HttpResponse<String>,
        status: Int,
        code: String,
    ) {
        assertEquals(status, response.statusCode(), response.body())
        assertEquals(code, response.tree()["code"].asString())
    }

    private fun HttpResponse<String>.tree() = json.readTree(body())

    private fun JsonNode.items(): List<JsonNode> = (0 until size()).map { get(it) }
}
