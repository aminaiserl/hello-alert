package com.amina.helloAlert.teams.api

import com.amina.helloAlert.support.Credentials
import com.amina.helloAlert.support.IntegrationTest
import com.amina.helloAlert.support.TestFixtures
import com.amina.helloAlert.support.TestHttp
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.web.server.LocalServerPort
import java.util.UUID

@IntegrationTest
class TeamControllerTest {
    @LocalServerPort
    private var port: Int = 0

    @Autowired
    private lateinit var fixtures: TestFixtures

    private val http by lazy { TestHttp(port) }

    @Test
    fun `admin creates a team and owner account without returning the password`() {
        val teamName = "Team-${UUID.randomUUID()}"
        val ownerEmail = "${UUID.randomUUID()}@example.com"

        val response =
            http.post(
                "/api/v1/teams",
                """
                {"name":"$teamName","description":"Created through API",
                 "owner":{"email":"$ownerEmail","fullName":"Casey Owner","defaultPassword":"temp-password"}}
                """.trimIndent(),
                Credentials.ADMIN,
            )

        assertEquals(201, response.statusCode(), response.body())
        assertTrue(response.body().contains(teamName))
        assertTrue(response.body().contains("\"role\":\"OWNER\""))
        assertFalse(response.body().contains("temp-password"))
        assertEquals(200, http.get("/api/v1/me", Credentials(ownerEmail, "temp-password")).statusCode())
    }

    @Test
    fun `admin creates a team owned by an existing user`() {
        val owner = fixtures.user(fullName = "Existing Owner")
        val teamName = "Existing-${UUID.randomUUID()}"

        val response = http.post("/api/v1/teams", """{"name":"$teamName","ownerUserId":"${owner.id}"}""", Credentials.ADMIN)

        assertEquals(201, response.statusCode(), response.body())
        assertTrue(response.body().contains("\"id\":\"${owner.id}\""), response.body())
        val me = http.get("/api/v1/me", owner.credentials).body()
        assertTrue(me.contains("\"teamName\":\"$teamName\""), me)
        assertTrue(me.contains("\"role\":\"OWNER\""), me)
    }

    @Test
    fun `rejects an unknown existing owner`() {
        val response =
            http.post("/api/v1/teams", """{"name":"Orphan-${UUID.randomUUID()}","ownerUserId":"${UUID.randomUUID()}"}""", Credentials.ADMIN)

        assertEquals(400, response.statusCode(), response.body())
        assertTrue(response.body().contains("\"code\":\"OWNER_NOT_FOUND\""), response.body())
    }

    @Test
    fun `requires exactly one way of choosing the owner`() {
        val user = fixtures.user()
        listOf(
            """{"name":"Neither-${UUID.randomUUID()}"}""",
            """{"name":"Both-${UUID.randomUUID()}","ownerUserId":"${user.id}",
               "owner":{"email":"${UUID.randomUUID()}@example.com","fullName":"X","defaultPassword":"pw"}}""",
            """{"name":" ","ownerUserId":"${user.id}"}""",
        ).forEach { body ->
            val response = http.post("/api/v1/teams", body, Credentials.ADMIN)

            assertEquals(400, response.statusCode(), response.body())
            assertTrue(response.body().contains("\"code\":\"INVALID_TEAM_OR_OWNER\""), response.body())
        }
    }

    @Test
    fun `rejects a duplicate team name with a stable code`() {
        val owner = fixtures.user()
        val name = "Dup-${UUID.randomUUID()}"
        http.post("/api/v1/teams", """{"name":"$name","ownerUserId":"${owner.id}"}""", Credentials.ADMIN)

        val response = http.post("/api/v1/teams", """{"name":"$name","ownerUserId":"${owner.id}"}""", Credentials.ADMIN)

        assertEquals(409, response.statusCode(), response.body())
        assertTrue(response.body().contains("\"code\":\"TEAM_ALREADY_EXISTS\""), response.body())
    }

    @Test
    fun `non-administrators cannot create teams`() {
        val user = fixtures.user()

        val response = http.post("/api/v1/teams", """{"name":"Sneaky-${UUID.randomUUID()}","ownerUserId":"${user.id}"}""", user.credentials)

        assertEquals(403, response.statusCode(), response.body())
        assertTrue(response.body().contains("\"code\":\"ADMIN_REQUIRED\""), response.body())
    }

    @Test
    fun `team creation requires authentication`() {
        val response = http.post("/api/v1/teams", """{"name":"Anon-${UUID.randomUUID()}"}""")

        assertEquals(401, response.statusCode())
    }
}
