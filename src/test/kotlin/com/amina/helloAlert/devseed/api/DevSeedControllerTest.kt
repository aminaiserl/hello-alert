package com.amina.helloAlert.devseed.api

import com.amina.helloAlert.support.Credentials
import com.amina.helloAlert.support.IntegrationTest
import com.amina.helloAlert.support.TestFixtures
import com.amina.helloAlert.support.TestHttp
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.web.server.LocalServerPort
import org.springframework.test.context.ActiveProfiles
import tools.jackson.databind.JsonNode
import tools.jackson.databind.json.JsonMapper
import java.net.http.HttpResponse

@IntegrationTest
@ActiveProfiles("dev")
class DevSeedControllerTest {
    @LocalServerPort
    private var port: Int = 0

    @Autowired
    private lateinit var fixtures: TestFixtures

    private val http by lazy { TestHttp(port) }
    private val json = JsonMapper.builder().build()

    @Test
    fun `only the administrator seeds`() {
        assertEquals(401, http.post(SEED, null).statusCode())
        assertEquals(403, http.post(SEED, null, fixtures.user().credentials).statusCode())
    }

    @Test
    fun `seeds a demo team whose responder is on call now, with services and playbooks`() {
        val response = http.post(SEED, null, Credentials.ADMIN)

        assertEquals(200, response.statusCode(), response.body())
        val seed = response.tree()
        val teamId = seed["team"]["id"].asString()
        val password = seed["password"].asString()
        val users = seed["users"].associateBy { it["role"].asString() + ":" + it["email"].asString() }
        val owner = seed["users"].single { it["role"].asString() == "OWNER" }
        val responders = seed["users"].filter { it["role"].asString() == "RESPONDER" }
        assertEquals(2, responders.size, users.keys.toString())
        assertEquals(1, seed["users"].count { it["role"].asString() == "REPORTER" }, users.keys.toString())

        val ownerLogin = Credentials(owner["email"].asString(), password)
        val members = http.get("/api/v1/teams/$teamId", ownerLogin).tree()["members"]
        assertEquals(3, members.size(), members.toString())

        val onCall = seed["onCall"]
        assertEquals(responders.first()["id"].asString(), onCall["userId"].asString())
        val responderLogin = Credentials(onCall["email"].asString(), password)
        val current = http.get("/api/v1/teams/$teamId/oncall/current", responderLogin)
        assertEquals(200, current.statusCode(), current.body())
        assertEquals(onCall["userId"].asString(), current.tree()["shift"]["userId"].asString())

        assertEquals(2, seed["services"].size())
        val listed = http.get("/api/v1/services?teamId=$teamId", ownerLogin)
        assertEquals(200, listed.statusCode(), listed.body())
        val services = listed.tree()
        assertEquals(ids(seed["services"]), ids(services), "$seed\n$services")

        val playbooks = http.get("/api/v1/teams/$teamId/playbooks", responderLogin).tree()
        assertEquals(2, playbooks.size(), playbooks.toString())
        seed["playbooks"].forEach { summary ->
            assertEquals(1, summary["serviceIds"].size(), summary.toString())
            val playbook = http.get("/api/v1/playbooks/${summary["id"].asString()}", responderLogin).tree()
            val commands = playbook["sections"].flatMap { it["commands"] }
            assertTrue(commands.size >= 3, playbook.toString())
            assertTrue(commands.all { it["language"].asString() == "bash" }, playbook.toString())
            assertTrue(commands.any { it["placeholders"].size() > 0 }, playbook.toString())
        }

        val reporter = seed["users"].single { it["role"].asString() == "REPORTER" }
        assertEquals(200, http.get("/api/v1/me", Credentials(reporter["email"].asString(), password)).statusCode())
    }

    @Test
    fun `seeding again returns what exists without duplicating it`() {
        val first = http.post(SEED, null, Credentials.ADMIN).tree()
        val second = http.post(SEED, null, Credentials.ADMIN)

        assertEquals(200, second.statusCode(), second.body())
        val again = second.tree()
        assertEquals(first["team"]["id"], again["team"]["id"])
        assertEquals(first["users"].map { it["id"] }, again["users"].map { it["id"] })
        assertEquals(first["services"].map { it["id"] }, again["services"].map { it["id"] })
        assertEquals(first["playbooks"].map { it["id"] }, again["playbooks"].map { it["id"] })
        assertEquals(first["onCall"]["userId"], again["onCall"]["userId"])

        val teamId = again["team"]["id"].asString()
        val teams = http.get("/api/v1/teams", Credentials.ADMIN).tree().filter { it["name"] == again["team"]["name"] }
        assertEquals(1, teams.size)
        assertEquals(2, http.get("/api/v1/services?teamId=$teamId", Credentials.ADMIN).tree().size())
        assertEquals(2, http.get("/api/v1/teams/$teamId/playbooks", Credentials.ADMIN).tree().size())
        val overrides = http.get("/api/v1/teams/$teamId/oncall/overrides", Credentials.ADMIN).tree()
        assertTrue(overrides.size() <= 1, overrides.toString())
    }

    private fun HttpResponse<String>.tree(): JsonNode = json.readTree(body())

    private fun ids(array: JsonNode): Set<String> = (0 until array.size()).map { array[it]["id"].asString() }.toSet()

    private companion object {
        const val SEED = "/api/v1/dev/seed"
    }
}
