package com.amina.helloAlert.alerts.api

import com.amina.helloAlert.identity.application.TeamRole
import com.amina.helloAlert.notifications.application.NotificationStore
import com.amina.helloAlert.support.Credentials
import com.amina.helloAlert.support.IntegrationTest
import com.amina.helloAlert.support.TestFixtures
import com.amina.helloAlert.support.TestHttp
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.web.server.LocalServerPort
import java.net.http.HttpResponse
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.UUID

@IntegrationTest
class AlertControllerTest {
    @LocalServerPort
    private var port: Int = 0

    @Autowired
    private lateinit var fixtures: TestFixtures

    @Autowired
    private lateinit var notifications: NotificationStore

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

    private inner class Team {
        val owner = fixtures.user(fullName = "Olive Owner")
        val id = fixtures.team(owner = owner)
        val responder = fixtures.user(fullName = "Rita Responder").also { fixtures.member(id, it, TeamRole.RESPONDER) }
        val serviceId: String =
            idOf(http.post("/api/v1/teams/$id/services", """{"name":"Svc ${UUID.randomUUID()}"}""", owner.credentials).body())
    }

    private fun report(
        serviceId: String,
        auth: Credentials,
        severity: Int = 2,
    ) = http.post(
        "/api/v1/alerts",
        """{"title":"Checkout is down","description":"502s","serviceId":"$serviceId","severity":$severity}""",
        auth,
    )

    @Test
    fun `anyone reports an alert that is routed to the on-call responder, who acknowledges and resolves it`() {
        val team = Team()
        val startDate = LocalDate.now(ZoneOffset.UTC).minusWeeks(1)
        http.put(
            "/api/v1/teams/${team.id}/oncall/rotation",
            """{"userIds":["${team.responder.id}"],"startDate":"$startDate"}""",
            team.owner.credentials,
        )
        val reporter = fixtures.user(fullName = "Paul Reporter")

        val created = report(team.serviceId, reporter.credentials, severity = 1)

        assertEquals(201, created.statusCode(), created.body())
        assertTrue(created.body().contains(""""teamId":"${team.id}""""), created.body())
        assertTrue(created.body().contains(""""status":"CREATED","routingState":"ROUTED","reporterId":"${reporter.id}""""), created.body())
        val alertId = idOf(created.body())
        assertEquals(listOf("ALERT_ASSIGNED"), notifications.list(team.responder.id, false, 10).map { it.type })

        val detail = http.get("/api/v1/alerts/$alertId", reporter.credentials)
        assertEquals(200, detail.statusCode(), detail.body())
        assertTrue(detail.body().contains(""""reporter":{"userId":"${reporter.id}","fullName":"Paul Reporter"}"""), detail.body())
        assertTrue(
            detail.body().contains(""""step":"RESPONDER","recipients":[{"userId":"${team.responder.id}","fullName":"Rita Responder"}]"""),
            detail.body(),
        )
        assertTrue(detail.body().contains(""""nextEscalationAt":"20"""), detail.body())

        val acknowledged = http.post("/api/v1/alerts/$alertId/acknowledge", null, team.responder.credentials)
        assertEquals(200, acknowledged.statusCode(), acknowledged.body())
        assertTrue(acknowledged.body().contains(""""acknowledgedBy":"${team.responder.id}""""), acknowledged.body())
        assertTrue(http.get("/api/v1/alerts/$alertId", team.owner.credentials).body().endsWith(""""nextEscalationAt":null}"""))
        assertCode(409, "ILLEGAL_ALERT_TRANSITION", http.post("/api/v1/alerts/$alertId/acknowledge", null, team.owner.credentials))
        assertEquals(200, http.post("/api/v1/alerts/$alertId/resolve", null, team.owner.credentials).statusCode())
        val closed = http.post("/api/v1/alerts/$alertId/close", null, team.owner.credentials)
        assertTrue(closed.body().contains(""""status":"CLOSED""""), closed.body())
    }

    @Test
    fun `an alert of a team with nobody on call notifies every member and needs attention`() {
        val team = Team()

        val created = report(team.serviceId, team.responder.credentials)

        assertTrue(created.body().contains(""""routingState":"NEEDS_ATTENTION""""), created.body())
        assertEquals(1, notifications.unreadCount(team.owner.id))
        assertEquals(1, notifications.unreadCount(team.responder.id))
    }

    @Test
    fun `changes severity with a reason and lists alerts with filters`() {
        val team = Team()
        val other = Team()
        val critical = idOf(report(team.serviceId, team.responder.credentials, severity = 1).body())
        val moderate = idOf(report(team.serviceId, other.owner.credentials, severity = 3).body())
        val elsewhere = idOf(report(other.serviceId, other.owner.credentials).body())

        val changed = http.post("/api/v1/alerts/$moderate/severity", """{"severity":2,"reason":"More users"}""", team.owner.credentials)
        assertEquals(200, changed.statusCode(), changed.body())
        assertTrue(changed.body().contains(""""severity":2"""), changed.body())
        assertTrue(
            http.get("/api/v1/alerts/$moderate", team.owner.credentials).body().contains(
                """"type":"SEVERITY_CHANGED","actor":{"userId":"${team.owner.id}","fullName":"Olive Owner"}""",
            ),
        )
        assertCode(
            400,
            "INVALID_SEVERITY_CHANGE",
            http.post("/api/v1/alerts/$moderate/severity", """{"severity":1,"reason":""}""", team.owner.credentials),
        )

        fun ids(
            query: String,
            auth: Credentials,
        ) = Regex(""""id":"([^"]+)"""").findAll(http.get("/api/v1/alerts$query", auth).body()).map { it.groupValues[1] }.toList()
        assertEquals(listOf(moderate, critical), ids("", team.responder.credentials))
        assertEquals(listOf(critical), ids("?severity=1", team.responder.credentials))
        assertEquals(listOf(elsewhere, moderate), ids("?mine=true", other.owner.credentials))
        assertEquals(listOf(elsewhere), ids("?teamId=${other.id}", other.owner.credentials))
        assertEquals(emptyList<String>(), ids("?status=ACKNOWLEDGED&teamId=${team.id}", Credentials.ADMIN))
    }

    @Test
    fun `rejects invalid alerts and enforces the permission matrix`() {
        val team = Team()
        val stranger = fixtures.user()
        val alertId = idOf(report(team.serviceId, team.responder.credentials).body())

        assertCode(400, "INVALID_ALERT", report(team.serviceId, stranger.credentials, severity = 4))
        assertCode(400, "INVALID_ALERT", report(UUID.randomUUID().toString(), stranger.credentials))
        assertCode(400, "MALFORMED_REQUEST", http.post("/api/v1/alerts", """{"title":"x"}""", stranger.credentials))
        assertCode(403, "NOT_A_TEAM_MEMBER", http.post("/api/v1/alerts/$alertId/acknowledge", null, stranger.credentials))
        assertCode(403, "NOT_A_TEAM_MEMBER", http.get("/api/v1/alerts/$alertId", stranger.credentials))
        assertCode(404, "ALERT_NOT_FOUND", http.get("/api/v1/alerts/${UUID.randomUUID()}", Credentials.ADMIN))
        assertEquals(401, http.get("/api/v1/alerts").statusCode())
    }
}
