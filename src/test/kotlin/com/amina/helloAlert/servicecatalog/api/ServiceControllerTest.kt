package com.amina.helloAlert.servicecatalog.api

import com.amina.helloAlert.identity.application.TeamRole
import com.amina.helloAlert.servicecatalog.application.ServiceDirectory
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
import java.net.http.HttpResponse
import java.util.UUID

@IntegrationTest
class ServiceControllerTest {
    @LocalServerPort
    private var port: Int = 0

    @Autowired
    private lateinit var fixtures: TestFixtures

    @Autowired
    private lateinit var directory: ServiceDirectory

    private val http by lazy { TestHttp(port) }
    private val token = UUID.randomUUID().toString().take(8)

    @Test
    fun `an owner creates a service that every user can list and read`() {
        val owner = fixtures.user()
        val team = fixtures.team(name = "Payments $token", owner = owner)
        val stranger = fixtures.user()

        val created =
            http.post(
                "/api/v1/teams/$team/services",
                serviceJson("Checkout $token", "Takes payments", "https://runbooks.example/checkout"),
                owner.credentials,
            )

        assertEquals(201, created.statusCode(), created.body())
        val id = created.idField()
        assertTrue(created.body().contains("\"teamName\":\"Payments $token\""), created.body())
        assertTrue(created.body().contains("\"runbookUrl\":\"https://runbooks.example/checkout\""), created.body())
        val list = http.get("/api/v1/services?query=$token", stranger.credentials)
        assertEquals(200, list.statusCode(), list.body())
        assertTrue(list.body().contains("\"id\":\"$id\""), list.body())
        assertTrue(list.body().contains("\"teamId\":\"$team\""), list.body())
        assertEquals(200, http.get("/api/v1/services/$id", stranger.credentials).statusCode())
        assertEquals("Payments $token", directory.find(UUID.fromString(id))?.teamName)
    }

    @Test
    fun `lists services filtered by team and text`() {
        val first = fixtures.team(name = "Alpha $token")
        val second = fixtures.team(name = "Beta $token")
        createAsAdmin(first, "Api $token")
        createAsAdmin(second, "Worker $token")
        val user = fixtures.user()

        val byTeam = http.get("/api/v1/services?teamId=$second", user.credentials).body()
        val byText = http.get("/api/v1/services?query=api%20$token", user.credentials).body()

        assertTrue(byTeam.contains("Worker $token") && !byTeam.contains("Api $token"), byTeam)
        assertTrue(byText.contains("Api $token") && !byText.contains("Worker $token"), byText)
    }

    @Test
    fun `an owner edits and archives their service`() {
        val owner = fixtures.user()
        val team = fixtures.team(owner = owner)
        val id = createAsAdmin(team, "Billing $token")

        val updated = http.patch("/api/v1/services/$id", """{"name":"Billing v2 $token","runbookUrl":""}""", owner.credentials)

        assertEquals(200, updated.statusCode(), updated.body())
        assertTrue(updated.body().contains("\"name\":\"Billing v2 $token\""), updated.body())
        assertTrue(updated.body().contains("\"runbookUrl\":null"), updated.body())

        val archived = http.post("/api/v1/services/$id/archive", null, owner.credentials)

        assertEquals(204, archived.statusCode(), archived.body())
        assertNull(directory.find(UUID.fromString(id)))
        val missing = http.get("/api/v1/services/$id", owner.credentials)
        assertEquals(404, missing.statusCode())
        assertTrue(missing.body().contains("\"code\":\"SERVICE_NOT_FOUND\""), missing.body())
        assertFalse(http.get("/api/v1/services?query=$token", owner.credentials).body().contains(id))
    }

    @Test
    fun `rejects invalid and duplicate services with stable codes`() {
        val team = fixtures.team()
        createAsAdmin(team, "Unique $token")

        val invalid = http.post("/api/v1/teams/$team/services", serviceJson(" ", "", null), Credentials.ADMIN)
        val badLink = http.post("/api/v1/teams/$team/services", serviceJson("Link $token", "", "javascript:alert(1)"), Credentials.ADMIN)
        val duplicate = http.post("/api/v1/teams/$team/services", serviceJson("UNIQUE $token", "", null), Credentials.ADMIN)

        assertEquals(400, invalid.statusCode())
        assertTrue(invalid.body().contains("\"code\":\"INVALID_SERVICE\""), invalid.body())
        assertEquals(400, badLink.statusCode())
        assertTrue(badLink.body().contains("\"code\":\"INVALID_SERVICE\""), badLink.body())
        assertEquals(409, duplicate.statusCode())
        assertTrue(duplicate.body().contains("\"code\":\"SERVICE_NAME_TAKEN\""), duplicate.body())
    }

    @Test
    fun `responders and other teams' owners cannot manage a team's services`() {
        val team = fixtures.team()
        val responder = fixtures.user()
        fixtures.member(team, responder, TeamRole.RESPONDER)
        val otherOwner = fixtures.user()
        fixtures.team(owner = otherOwner)
        val id = createAsAdmin(team, "Guarded $token")

        listOf(responder, otherOwner).forEach { user ->
            listOf(
                http.post("/api/v1/teams/$team/services", serviceJson("Nope $token", "", null), user.credentials),
                http.patch("/api/v1/services/$id", """{"name":"Nope $token"}""", user.credentials),
                http.post("/api/v1/services/$id/archive", null, user.credentials),
            ).forEach { response ->
                assertEquals(403, response.statusCode(), response.body())
                assertTrue(response.body().contains("\"code\":\"NOT_A_TEAM_OWNER\""), response.body())
            }
        }
        assertEquals(
            404,
            http.post("/api/v1/teams/${UUID.randomUUID()}/services", serviceJson("X $token", "", null), Credentials.ADMIN).statusCode(),
        )
    }

    @Test
    fun `only the administrator reassigns a service and future lookups route to the new team`() {
        val owner = fixtures.user()
        val from = fixtures.team(owner = owner)
        val to = fixtures.team(name = "Target $token")
        val id = createAsAdmin(from, "Moving $token")

        val denied = http.post("/api/v1/services/$id/reassign", """{"teamId":"$to"}""", owner.credentials)
        assertEquals(403, denied.statusCode(), denied.body())
        assertTrue(denied.body().contains("\"code\":\"ADMIN_REQUIRED\""), denied.body())
        val unknownTeam = http.post("/api/v1/services/$id/reassign", """{"teamId":"${UUID.randomUUID()}"}""", Credentials.ADMIN)
        assertEquals(404, unknownTeam.statusCode())
        assertTrue(unknownTeam.body().contains("\"code\":\"TEAM_NOT_FOUND\""), unknownTeam.body())

        val moved = http.post("/api/v1/services/$id/reassign", """{"teamId":"$to"}""", Credentials.ADMIN)

        assertEquals(200, moved.statusCode(), moved.body())
        assertTrue(moved.body().contains("\"teamName\":\"Target $token\""), moved.body())
        assertEquals(to, directory.find(UUID.fromString(id))?.teamId)
        assertEquals(403, http.patch("/api/v1/services/$id", """{"name":"X $token"}""", owner.credentials).statusCode())
    }

    @Test
    fun `requires authentication`() {
        assertEquals(401, http.get("/api/v1/services").statusCode())
    }

    private fun createAsAdmin(
        teamId: UUID,
        name: String,
    ): String {
        val response = http.post("/api/v1/teams/$teamId/services", serviceJson(name, "About $name", null), Credentials.ADMIN)
        assertEquals(201, response.statusCode(), response.body())
        return response.idField()
    }

    private fun HttpResponse<String>.idField() = body().substringAfter("\"id\":\"").substringBefore("\"")

    private fun serviceJson(
        name: String,
        description: String,
        runbookUrl: String?,
    ) = """{"name":"$name","description":"$description","runbookUrl":${runbookUrl?.let { "\"$it\"" } ?: "null"}}"""
}
