package com.amina.helloAlert.identity.api

import com.amina.helloAlert.identity.application.TeamRole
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

@IntegrationTest
class MeControllerTest {
    @LocalServerPort
    private var port: Int = 0

    @Autowired
    private lateinit var fixtures: TestFixtures

    private val http by lazy { TestHttp(port) }

    @Test
    fun `returns the bootstrap administrator`() {
        val response = http.get("/api/v1/me", Credentials.ADMIN)

        assertEquals(200, response.statusCode(), response.body())
        assertTrue(response.body().contains("\"isAdmin\":true"), response.body())
    }

    @Test
    fun `returns a database user with their team roles`() {
        val user = fixtures.user(fullName = "Rita Responder")
        val team = fixtures.team(name = "Me-${user.id}")
        fixtures.member(team, user, TeamRole.RESPONDER)

        val response = http.get("/api/v1/me", user.credentials)

        assertEquals(200, response.statusCode(), response.body())
        assertTrue(response.body().contains("\"fullName\":\"Rita Responder\""))
        assertTrue(response.body().contains("\"teamId\":\"$team\""))
        assertTrue(response.body().contains("\"role\":\"RESPONDER\""))
    }

    @Test
    fun `rejects missing or wrong credentials with a JSON error and no browser challenge`() {
        val user = fixtures.user()
        listOf(null, Credentials(user.email, "wrong")).forEach { credentials ->
            val response = http.get("/api/v1/me", credentials)

            assertEquals(401, response.statusCode())
            assertTrue(response.body().contains("\"code\":\"UNAUTHENTICATED\""), response.body())
            assertFalse(response.headers().firstValue("WWW-Authenticate").isPresent)
        }
    }

    @Test
    fun `echoes a correlation id`() {
        val response = http.get("/api/v1/me", Credentials.ADMIN)

        assertTrue(response.headers().firstValue("X-Correlation-Id").isPresent)
    }
}
