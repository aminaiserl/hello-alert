package com.amina.helloAlert.identity.api

import com.amina.helloAlert.identity.application.TeamAccess
import com.amina.helloAlert.identity.application.TeamRole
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
import java.util.UUID

@IntegrationTest
class UserControllerTest {
    @LocalServerPort
    private var port: Int = 0

    @Autowired
    private lateinit var fixtures: TestFixtures

    @Autowired
    private lateinit var teamAccess: TeamAccess

    private val http by lazy { TestHttp(port) }

    @Test
    fun `admin creates a user who can then sign in`() {
        val email = "${UUID.randomUUID()}@Example.com"

        val response = http.post("/api/v1/users", userJson(email, "Nora New", "first-pw"), Credentials.ADMIN)

        assertEquals(201, response.statusCode(), response.body())
        assertTrue(response.body().contains("\"email\":\"${email.lowercase()}\""), response.body())
        assertTrue(response.body().contains("\"isAdmin\":false"), response.body())
        assertFalse(response.body().contains("first-pw"))
        assertEquals(200, http.get("/api/v1/me", Credentials(email, "first-pw")).statusCode())
    }

    @Test
    fun `rejects invalid and duplicate users with stable codes`() {
        val existing = fixtures.user()

        val invalid = http.post("/api/v1/users", userJson("nope", "Name", "pw"), Credentials.ADMIN)
        val duplicate = http.post("/api/v1/users", userJson(existing.email.uppercase(), "Name", "pw"), Credentials.ADMIN)

        assertEquals(400, invalid.statusCode())
        assertTrue(invalid.body().contains("\"code\":\"INVALID_USER\""), invalid.body())
        assertEquals(409, duplicate.statusCode())
        assertTrue(duplicate.body().contains("\"code\":\"USER_ALREADY_EXISTS\""), duplicate.body())
    }

    @Test
    fun `admin searches users with paging`() {
        val token = UUID.randomUUID().toString().take(8)
        fixtures.user(fullName = "Ann $token")
        fixtures.user(fullName = "Ben $token")

        val response = http.get("/api/v1/users?query=$token&page=0&size=1", Credentials.ADMIN)

        assertEquals(200, response.statusCode(), response.body())
        assertTrue(response.body().contains("\"fullName\":\"Ann $token\""), response.body())
        assertFalse(response.body().contains("Ben $token"))
        assertTrue(response.body().contains("\"total\":2"), response.body())
    }

    @Test
    fun `admin resets a password`() {
        val user = fixtures.user(password = "old-password")

        val response = http.put("/api/v1/users/${user.id}/password", """{"password":"new-password"}""", Credentials.ADMIN)

        assertEquals(204, response.statusCode(), response.body())
        assertEquals(401, http.get("/api/v1/me", user.credentials).statusCode())
        assertEquals(200, http.get("/api/v1/me", Credentials(user.email, "new-password")).statusCode())
        val unknown = http.put("/api/v1/users/${UUID.randomUUID()}/password", """{"password":"x"}""", Credentials.ADMIN)
        assertEquals(404, unknown.statusCode())
        assertTrue(unknown.body().contains("\"code\":\"USER_NOT_FOUND\""), unknown.body())
    }

    @Test
    fun `deactivated users cannot authenticate and lose their memberships`() {
        val user = fixtures.user()
        val team = fixtures.team()
        fixtures.member(team, user, TeamRole.RESPONDER)
        assertEquals(200, http.get("/api/v1/me", user.credentials).statusCode())

        val response = http.delete("/api/v1/users/${user.id}", Credentials.ADMIN)

        assertEquals(204, response.statusCode(), response.body())
        assertEquals(401, http.get("/api/v1/me", user.credentials).statusCode())
        assertNull(teamAccess.roleOf(user.id, team))
        val search = http.get("/api/v1/users?query=${user.email}", Credentials.ADMIN).body()
        assertFalse(search.contains(user.id.toString()), search)
    }

    @Test
    fun `refuses to deactivate the administrator or a team owner`() {
        val owner = fixtures.user()
        fixtures.team(owner = owner)
        val adminId =
            http
                .get("/api/v1/me", Credentials.ADMIN)
                .body()
                .substringAfter("\"id\":\"")
                .substringBefore("\"")

        val admin = http.delete("/api/v1/users/$adminId", Credentials.ADMIN)
        val ownerResponse = http.delete("/api/v1/users/${owner.id}", Credentials.ADMIN)

        assertEquals(409, admin.statusCode())
        assertTrue(admin.body().contains("\"code\":\"CANNOT_DEACTIVATE_ADMINISTRATOR\""), admin.body())
        assertEquals(409, ownerResponse.statusCode())
        assertTrue(ownerResponse.body().contains("\"code\":\"USER_OWNS_TEAMS\""), ownerResponse.body())
    }

    @Test
    fun `only the administrator manages users`() {
        val user = fixtures.user()
        listOf(
            http.post("/api/v1/users", userJson("${UUID.randomUUID()}@example.com", "X", "pw"), user.credentials),
            http.get("/api/v1/users", user.credentials),
            http.put("/api/v1/users/${user.id}/password", """{"password":"x"}""", user.credentials),
            http.delete("/api/v1/users/${user.id}", user.credentials),
        ).forEach { response ->
            assertEquals(403, response.statusCode(), response.body())
            assertTrue(response.body().contains("\"code\":\"ADMIN_REQUIRED\""), response.body())
        }
    }

    private fun userJson(
        email: String,
        fullName: String,
        password: String,
    ) = """{"email":"$email","fullName":"$fullName","initialPassword":"$password"}"""
}
