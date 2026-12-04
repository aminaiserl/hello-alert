package com.amina.helloAlert.incidents.api

import com.amina.helloAlert.identity.application.TeamRole
import com.amina.helloAlert.incidents.application.IncidentReader
import com.amina.helloAlert.incidents.application.IncidentStatus
import com.amina.helloAlert.incidents.application.IncidentTimeline
import com.amina.helloAlert.incidents.application.NewTimelineEntry
import com.amina.helloAlert.incidents.application.events.IncidentStatusChanged
import com.amina.helloAlert.incidents.application.events.IncidentTimelineChanged
import com.amina.helloAlert.support.Credentials
import com.amina.helloAlert.support.IntegrationTest
import com.amina.helloAlert.support.TestFixtures
import com.amina.helloAlert.support.TestHttp
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.TestConfiguration
import org.springframework.boot.test.web.server.LocalServerPort
import org.springframework.context.annotation.Import
import org.springframework.transaction.event.TransactionPhase
import org.springframework.transaction.event.TransactionalEventListener
import java.net.http.HttpResponse
import java.time.Instant
import java.util.UUID
import java.util.concurrent.CopyOnWriteArrayList

@IntegrationTest
@Import(IncidentControllerTest.RecordingListener::class)
class IncidentControllerTest {
    /** Receives the module's events the way other modules must listen to them: after commit. */
    @TestConfiguration
    class RecordingListener {
        val events = CopyOnWriteArrayList<Any>()

        @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
        fun timeline(event: IncidentTimelineChanged) {
            events += event
        }

        @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
        fun status(event: IncidentStatusChanged) {
            events += event
        }
    }

    @LocalServerPort
    private var port: Int = 0

    @Autowired
    private lateinit var fixtures: TestFixtures

    @Autowired
    private lateinit var listener: RecordingListener

    @Autowired
    private lateinit var reader: IncidentReader

    @Autowired
    private lateinit var timeline: IncidentTimeline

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

        fun alert(severity: Int = 2) =
            idOf(
                http
                    .post(
                        "/api/v1/alerts",
                        """{"title":"Checkout down","description":"502s","serviceId":"$serviceId","severity":$severity}""",
                        responder.credentials,
                    ).body(),
            )
    }

    @Test
    fun `a responder opens an incident, works it with notes and closes it with its alerts`() {
        val team = Team()
        val first = team.alert(severity = 3)
        val second = team.alert(severity = 2)

        val created =
            http.post(
                "/api/v1/incidents",
                """{"alertIds":["$first","$second"],"title":"Checkout outage"}""",
                team.responder.credentials,
            )

        assertEquals(201, created.statusCode(), created.body())
        assertTrue(
            created.body().contains(""""number":1,"key":"INC-1","title":"Checkout outage","status":"OPEN","severity":2"""),
            created.body(),
        )
        assertTrue(created.body().contains(""""commander":{"userId":"${team.responder.id}","fullName":"Rita Responder"}"""), created.body())
        val incidentId = idOf(created.body())
        assertEquals(listOf(first, second), reader.get(UUID.fromString(incidentId))!!.alerts.map { it.id.toString() })
        val incidentsOfAlert = http.get("/api/v1/incidents?alertId=$first", team.owner.credentials).body()
        assertTrue(incidentsOfAlert.contains(incidentId), incidentsOfAlert)

        val note = http.post("/api/v1/incidents/$incidentId/notes", """{"text":"Rolled back"}""", team.owner.credentials)
        assertEquals(201, note.statusCode(), note.body())
        assertTrue(
            note.body().contains(
                """"type":"NOTE","actor":{"userId":"${team.owner.id}","fullName":"Olive Owner"},"summary":"Rolled back","details":{"text":"Rolled back"}""",
            ),
        )

        listOf("INVESTIGATING", "RESOLVED", "CLOSED").forEach {
            val moved = http.post("/api/v1/incidents/$incidentId/status", """{"status":"$it"}""", team.responder.credentials)
            assertEquals(200, moved.statusCode(), moved.body())
        }

        val alert = http.get("/api/v1/alerts/$first", team.owner.credentials).body()
        assertTrue(alert.contains(""""status":"CLOSED""""), alert)
        assertTrue(alert.contains("Closed with INC-1"), alert)
        val entries = http.get("/api/v1/incidents/$incidentId/timeline", team.responder.credentials).body()
        assertEquals(
            listOf(
                "INCIDENT_OPENED",
                "ALERT_LINKED",
                "ALERT_LINKED",
                "NOTE",
                "STATUS_CHANGED",
                "STATUS_CHANGED",
                "STATUS_CHANGED",
                "ALERT_CLOSED",
                "ALERT_CLOSED",
            ),
            Regex(""""type":"([A-Z_]+)"""").findAll(entries).map { it.groupValues[1] }.toList(),
        )
        val events =
            listener.events.filter {
                (it as? IncidentTimelineChanged)?.incidentId?.toString() == incidentId ||
                    (it as? IncidentStatusChanged)?.incidentId?.toString() == incidentId
            }
        assertEquals(9, events.count { it is IncidentTimelineChanged })
        assertEquals(
            listOf(IncidentStatus.INVESTIGATING, IncidentStatus.RESOLVED, IncidentStatus.CLOSED),
            events.filterIsInstance<IncidentStatusChanged>().map { it.to },
        )
        assertCode(
            409,
            "INCIDENT_CLOSED",
            http.post("/api/v1/incidents/$incidentId/alerts", """{"alertId":"${team.alert()}"}""", team.owner.credentials),
        )
    }

    @Test
    fun `links, unlinks, overrides severity and reassigns the commander`() {
        val team = Team()
        val incidentId = idOf(http.post("/api/v1/incidents", """{"alertIds":["${team.alert(3)}"]}""", team.owner.credentials).body())
        val critical = team.alert(1)

        val linked = http.post("/api/v1/incidents/$incidentId/alerts", """{"alertId":"$critical"}""", team.responder.credentials)
        assertTrue(linked.body().contains(""""severity":1"""), linked.body())
        val unlinked = http.delete("/api/v1/incidents/$incidentId/alerts/$critical", team.responder.credentials)
        assertTrue(unlinked.body().contains(""""severity":3"""), unlinked.body())
        val severity =
            http.post(
                "/api/v1/incidents/$incidentId/severity",
                """{"severity":2,"reason":"Partners hit"}""",
                team.owner.credentials,
            )
        assertTrue(severity.body().contains(""""severity":2,"severityOverridden":true"""), severity.body())
        val commander = http.put("/api/v1/incidents/$incidentId/commander", """{"userId":"${team.responder.id}"}""", team.owner.credentials)
        assertTrue(commander.body().contains(""""commanderId":"${team.responder.id}""""), commander.body())
        assertCode(
            400,
            "INVALID_COMMANDER",
            http.put("/api/v1/incidents/$incidentId/commander", """{"userId":"${fixtures.user().id}"}""", team.owner.credentials),
        )
    }

    @Test
    fun `other modules append to the timeline and listeners hear about it after commit`() {
        val team = Team()
        val incidentId =
            UUID.fromString(
                idOf(http.post("/api/v1/incidents", """{"alertIds":["${team.alert()}"]}""", team.owner.credentials).body()),
            )

        val entry =
            timeline.append(
                incidentId,
                NewTimelineEntry("COPILOT_STEP_RAN", null, "Ran restart", mapOf("command" to "kubectl"), Instant.now()),
            )

        assertEquals(entry, timeline.list(incidentId).last())
        assertTrue(listener.events.contains(IncidentTimelineChanged(incidentId, UUID.fromString(team.id.toString()), entry.id)))
    }

    @Test
    fun `enforces validation and the permission matrix`() {
        val team = Team()
        val other = Team()
        val alert = team.alert()
        val stranger = fixtures.user()

        assertCode(400, "INVALID_INCIDENT", http.post("/api/v1/incidents", """{"alertIds":[]}""", team.owner.credentials))
        assertCode(
            400,
            "INVALID_INCIDENT",
            http.post("/api/v1/incidents", """{"alertIds":["$alert","${other.alert()}"]}""", Credentials.ADMIN),
        )
        assertCode(403, "NOT_A_TEAM_MEMBER", http.post("/api/v1/incidents", """{"alertIds":["$alert"]}""", stranger.credentials))
        val incidentId = idOf(http.post("/api/v1/incidents", """{"alertIds":["$alert"]}""", team.owner.credentials).body())
        assertCode(409, "ALERT_ALREADY_LINKED", http.post("/api/v1/incidents", """{"alertIds":["$alert"]}""", team.owner.credentials))
        assertCode(
            409,
            "ILLEGAL_INCIDENT_TRANSITION",
            http.post("/api/v1/incidents/$incidentId/status", """{"status":"CLOSED"}""", team.owner.credentials),
        )
        assertCode(409, "LAST_LINKED_ALERT", http.delete("/api/v1/incidents/$incidentId/alerts/$alert", team.owner.credentials))
        assertCode(400, "INVALID_NOTE", http.post("/api/v1/incidents/$incidentId/notes", """{"text":" "}""", team.owner.credentials))
        assertCode(403, "NOT_A_TEAM_MEMBER", http.get("/api/v1/incidents/$incidentId", stranger.credentials))
        assertCode(404, "INCIDENT_NOT_FOUND", http.get("/api/v1/incidents/${UUID.randomUUID()}/timeline", Credentials.ADMIN))
        assertEquals("[]", http.get("/api/v1/incidents", stranger.credentials).body())
    }
}
