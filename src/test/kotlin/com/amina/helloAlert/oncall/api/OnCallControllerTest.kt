package com.amina.helloAlert.oncall.api

import com.amina.helloAlert.identity.application.TeamRole
import com.amina.helloAlert.oncall.application.OnCallAssignment
import com.amina.helloAlert.oncall.application.OnCallDirectory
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
import java.time.DayOfWeek
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.temporal.ChronoUnit
import java.util.UUID

@IntegrationTest
class OnCallControllerTest {
    @LocalServerPort
    private var port: Int = 0

    @Autowired
    private lateinit var fixtures: TestFixtures

    @Autowired
    private lateinit var directory: OnCallDirectory

    private val http by lazy { TestHttp(port) }

    private fun assertCode(
        status: Int,
        code: String,
        response: HttpResponse<String>,
    ) {
        assertEquals(status, response.statusCode(), response.body())
        assertTrue(response.body().contains("\"code\":\"$code\""), response.body())
    }

    @Test
    fun `a team that never configured on-call reads the default settings`() {
        val owner = fixtures.user()
        val team = fixtures.team(owner = owner)

        val response = http.get("/api/v1/teams/$team/oncall/settings", owner.credentials)

        assertEquals(200, response.statusCode(), response.body())
        assertEquals(
            """{"timezone":"UTC","handoffDay":"MONDAY","handoffTime":"09:00","ackTimeoutMinutes":10,"configured":false}""",
            response.body(),
        )
    }

    @Test
    fun `the owner updates settings that members read and other modules use`() {
        val owner = fixtures.user()
        val team = fixtures.team(owner = owner)
        val responder = fixtures.user()
        fixtures.member(team, responder)

        val saved =
            http.put(
                "/api/v1/teams/$team/oncall/settings",
                """{"timezone":"Europe/Berlin","handoffDay":"WEDNESDAY","handoffTime":"14:30","ackTimeoutMinutes":25}""",
                owner.credentials,
            )

        assertEquals(200, saved.statusCode(), saved.body())
        val expected =
            """{"timezone":"Europe/Berlin","handoffDay":"WEDNESDAY","handoffTime":"14:30",""" +
                """"ackTimeoutMinutes":25,"configured":true}"""
        assertEquals(expected, saved.body())
        assertEquals(expected, http.get("/api/v1/teams/$team/oncall/settings", responder.credentials).body())
        assertEquals(DayOfWeek.WEDNESDAY, directory.settings(team).handoffDay)
        assertEquals(Duration.ofMinutes(25), directory.settings(team).ackTimeout)
    }

    @Test
    fun `rejects invalid settings and enforces the permission matrix`() {
        val owner = fixtures.user()
        val team = fixtures.team(owner = owner)
        val responder = fixtures.user()
        fixtures.member(team, responder)
        val stranger = fixtures.user()
        val valid = """{"timezone":"UTC","handoffDay":"MONDAY","handoffTime":"09:00","ackTimeoutMinutes":10}"""

        assertCode(
            400,
            "INVALID_ONCALL_SETTINGS",
            http.put("/api/v1/teams/$team/oncall/settings", valid.replace("UTC", "Mars/Base"), owner.credentials),
        )
        assertCode(
            400,
            "INVALID_ONCALL_SETTINGS",
            http.put("/api/v1/teams/$team/oncall/settings", valid.replace(":10}", ":61}"), owner.credentials),
        )
        assertCode(
            400,
            "MALFORMED_REQUEST",
            http.put("/api/v1/teams/$team/oncall/settings", valid.replace("MONDAY", "FUNDAY"), owner.credentials),
        )
        assertCode(403, "NOT_A_TEAM_OWNER", http.put("/api/v1/teams/$team/oncall/settings", valid, responder.credentials))
        assertCode(403, "NOT_A_TEAM_MEMBER", http.get("/api/v1/teams/$team/oncall/settings", stranger.credentials))
        assertCode(404, "TEAM_NOT_FOUND", http.get("/api/v1/teams/${UUID.randomUUID()}/oncall/settings", Credentials.ADMIN))
        assertEquals(200, http.put("/api/v1/teams/$team/oncall/settings", valid, Credentials.ADMIN).statusCode())
    }

    @Test
    fun `the owner sets the rotation and members see who is on call now and next`() {
        val owner = fixtures.user(fullName = "Olive Owner")
        val team = fixtures.team(owner = owner)
        val alice = fixtures.user(fullName = "Alice Responder")
        val bob = fixtures.user(fullName = "Bob Responder")
        fixtures.member(team, alice)
        fixtures.member(team, bob)
        // Every day is a handoff day for the start date: start the rotation this week's Monday or earlier.
        val startDate = LocalDate.now(ZoneOffset.UTC).minusWeeks(2)

        val saved =
            http.put(
                "/api/v1/teams/$team/oncall/rotation",
                """{"userIds":["${alice.id}","${bob.id}"],"startDate":"$startDate"}""",
                owner.credentials,
            )

        assertEquals(200, saved.statusCode(), saved.body())
        assertEquals(
            """{"startDate":"$startDate","members":[""" +
                """{"userId":"${alice.id}","fullName":"Alice Responder","active":true},""" +
                """{"userId":"${bob.id}","fullName":"Bob Responder","active":true}]}""",
            saved.body(),
        )
        val current = http.get("/api/v1/teams/$team/oncall/current", alice.credentials)
        assertEquals(200, current.statusCode(), current.body())
        assertTrue(current.body().contains("\"source\":\"ROTATION\""), current.body())
        val onCall = directory.currentResponder(team, Instant.now())!!
        assertEquals(OnCallAssignment.Source.ROTATION, onCall.source)
        assertTrue(current.body().contains("\"userId\":\"${onCall.userId}\""), current.body())

        val shifts = http.get("/api/v1/teams/$team/oncall/shifts", bob.credentials)
        assertEquals(200, shifts.statusCode(), shifts.body())
        assertTrue(shifts.body().contains("\"timezone\":\"UTC\""), shifts.body())
        assertTrue(shifts.body().contains("Alice Responder") && shifts.body().contains("Bob Responder"), shifts.body())
        // The default range is 8 weeks from now: 8 or 9 weekly shifts.
        val count = Regex("\"source\":\"ROTATION\"").findAll(shifts.body()).count()
        assertTrue(count in 8..9, shifts.body())
    }

    @Test
    fun `rejects a rotation with people outside the team`() {
        val owner = fixtures.user()
        val team = fixtures.team(owner = owner)
        val stranger = fixtures.user()

        val response =
            http.put(
                "/api/v1/teams/$team/oncall/rotation",
                """{"userIds":["${stranger.id}"],"startDate":"2026-12-07"}""",
                owner.credentials,
            )

        assertCode(400, "INVALID_ROTATION", response)
        assertEquals("""{"startDate":null,"members":[]}""", http.get("/api/v1/teams/$team/oncall/rotation", owner.credentials).body())
    }

    @Test
    fun `nobody is on call without a rotation`() {
        val owner = fixtures.user()
        val team = fixtures.team(owner = owner)

        val response = http.get("/api/v1/teams/$team/oncall/current", owner.credentials)

        assertEquals(200, response.statusCode(), response.body())
        assertTrue(response.body().contains("\"shift\":null"), response.body())
        assertNull(directory.currentResponder(team, Instant.now()))
    }

    @Test
    fun `the owner creates and deletes overrides that win over the rotation`() {
        val owner = fixtures.user(fullName = "Olive Owner")
        val team = fixtures.team(owner = owner)
        val alice = fixtures.user(fullName = "Alice Responder")
        val cover = fixtures.user(fullName = "Cover Person")
        fixtures.member(team, alice)
        fixtures.member(team, cover)
        http.put(
            "/api/v1/teams/$team/oncall/rotation",
            """{"userIds":["${alice.id}"],"startDate":"${LocalDate.now(ZoneOffset.UTC).minusWeeks(1)}"}""",
            owner.credentials,
        )
        val startsAt = Instant.now().minus(1, ChronoUnit.HOURS).truncatedTo(ChronoUnit.SECONDS)
        val endsAt = startsAt.plus(1, ChronoUnit.DAYS)

        val created =
            http.post(
                "/api/v1/teams/$team/oncall/overrides",
                """{"userId":"${cover.id}","startsAt":"$startsAt","endsAt":"$endsAt"}""",
                owner.credentials,
            )

        assertEquals(201, created.statusCode(), created.body())
        assertTrue(created.body().contains("\"fullName\":\"Cover Person\""), created.body())
        assertTrue(created.body().contains("\"startsAt\":\"$startsAt\""), created.body())
        val id = created.body().substringAfter("\"id\":\"").substringBefore("\"")
        assertEquals(cover.id, directory.currentResponder(team, Instant.now())?.userId)
        val current = http.get("/api/v1/teams/$team/oncall/current", alice.credentials).body()
        assertTrue(current.contains("\"source\":\"OVERRIDE\"") && current.contains("\"overrideId\":\"$id\""), current)
        assertTrue(http.get("/api/v1/teams/$team/oncall/overrides", alice.credentials).body().contains(id))

        assertCode(403, "NOT_A_TEAM_OWNER", http.delete("/api/v1/teams/$team/oncall/overrides/$id", alice.credentials))
        assertEquals(204, http.delete("/api/v1/teams/$team/oncall/overrides/$id", owner.credentials).statusCode())

        assertEquals(alice.id, directory.currentResponder(team, Instant.now())?.userId)
        assertFalse(http.get("/api/v1/teams/$team/oncall/overrides", alice.credentials).body().contains(id))
        assertCode(404, "ONCALL_OVERRIDE_NOT_FOUND", http.delete("/api/v1/teams/$team/oncall/overrides/$id", owner.credentials))
    }

    @Test
    fun `rejects invalid overrides`() {
        val owner = fixtures.user()
        val team = fixtures.team(owner = owner)
        val responder = fixtures.user()
        fixtures.member(team, responder, TeamRole.RESPONDER)
        val startsAt = Instant.now().plus(1, ChronoUnit.DAYS).truncatedTo(ChronoUnit.SECONDS)

        assertCode(
            400,
            "INVALID_OVERRIDE",
            http.post(
                "/api/v1/teams/$team/oncall/overrides",
                """{"userId":"${responder.id}","startsAt":"$startsAt","endsAt":"$startsAt"}""",
                owner.credentials,
            ),
        )
        assertCode(
            403,
            "NOT_A_TEAM_OWNER",
            http.post(
                "/api/v1/teams/$team/oncall/overrides",
                """{"userId":"${responder.id}","startsAt":"$startsAt","endsAt":"${startsAt.plusSeconds(60)}"}""",
                responder.credentials,
            ),
        )
    }

    @Test
    fun `the shift range is validated`() {
        val owner = fixtures.user()
        val team = fixtures.team(owner = owner)

        assertCode(
            400,
            "INVALID_SHIFT_RANGE",
            http.get("/api/v1/teams/$team/oncall/shifts?from=2026-12-01T00:00:00Z&to=2027-03-02T00:00:00Z", owner.credentials),
        )
        assertCode(
            400,
            "MALFORMED_REQUEST",
            http.get("/api/v1/teams/$team/oncall/shifts?from=yesterday", owner.credentials),
        )
        val ok = http.get("/api/v1/teams/$team/oncall/shifts?from=2026-12-01T00:00:00Z&to=2027-03-01T00:00:00Z", owner.credentials)
        assertEquals(200, ok.statusCode(), ok.body())
        assertEquals(
            """{"from":"2026-12-01T00:00:00Z","to":"2027-03-01T00:00:00Z","timezone":"UTC","shifts":[]}""",
            ok.body(),
        )
    }

    @Test
    fun `requires authentication`() {
        assertEquals(401, http.get("/api/v1/teams/${UUID.randomUUID()}/oncall/current").statusCode())
    }
}
