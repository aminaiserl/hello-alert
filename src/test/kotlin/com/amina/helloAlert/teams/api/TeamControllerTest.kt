package com.amina.helloAlert.teams.api

import com.amina.helloAlert.support.IntegrationTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.springframework.boot.test.web.server.LocalServerPort
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.util.Base64
import java.util.UUID

@IntegrationTest
class TeamControllerTest {
    private val httpClient = HttpClient.newHttpClient()

    @LocalServerPort
    private var port: Int = 0

    @Test
    fun `admin creates a team and owner account without returning the password`() {
        val teamName = "Team-${UUID.randomUUID()}"
        val ownerEmail = "${UUID.randomUUID()}@example.com"
        val requestBody =
            """
            {"name":"$teamName","description":"Created through API",
             "owner":{"email":"$ownerEmail","fullName":"Casey Owner","defaultPassword":"temp-password"}}
            """.trimIndent()

        val response =
            httpClient.send(
                HttpRequest
                    .newBuilder(URI(url()))
                    .header("Authorization", basicAuth("admin", "admin"))
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(requestBody))
                    .build(),
                HttpResponse.BodyHandlers.ofString(),
            )

        assertEquals(201, response.statusCode(), "Response was: ${response.body()}")
        assertNotNull(response.body())
        assertTrue(response.body().contains(teamName))
        assertTrue(response.body().contains("OWNER"))
        assertFalse(response.body().contains("temp-password"))
    }

    @Test
    fun `team creation requires the default administrator credentials`() {
        val requestBody =
            """
            {"name":"Unauthorized-${UUID.randomUUID()}",
             "owner":{"email":"unauthorized@example.com","fullName":"No Access","defaultPassword":"temp-password"}}
            """.trimIndent()
        val response =
            httpClient.send(
                HttpRequest
                    .newBuilder(URI(url()))
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(requestBody))
                    .build(),
                HttpResponse.BodyHandlers.ofString(),
            )

        assertEquals(401, response.statusCode())
    }

    private fun url() = "http://localhost:$port/api/v1/teams"

    private fun basicAuth(
        username: String,
        password: String,
    ): String {
        val credentials = Base64.getEncoder().encodeToString("$username:$password".toByteArray())
        return "Basic $credentials"
    }
}
