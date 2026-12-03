package com.amina.helloAlert.teams.api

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
class TeamMembershipControllerTest {
    @LocalServerPort
    private var port: Int = 0

    @Autowired
    private lateinit var fixtures: TestFixtures

    @Autowired
    private lateinit var teamAccess: TeamAccess

    private val http by lazy { TestHttp(port) }

    @Test
    fun `the administrator lists all teams and members list only their own`() {
        val member = fixtures.user()
        val mine = fixtures.team(name = "Mine-${UUID.randomUUID()}")
        val other = fixtures.team(name = "Other-${UUID.randomUUID()}")
        fixtures.member(mine, member, TeamRole.RESPONDER)

        val adminList = http.get("/api/v1/teams", Credentials.ADMIN).body()
        val memberList = http.get("/api/v1/teams", member.credentials)

        assertTrue(adminList.contains("\"id\":\"$mine\"") && adminList.contains("\"id\":\"$other\""), adminList)
        assertEquals(200, memberList.statusCode(), memberList.body())
        assertTrue(memberList.body().contains("\"id\":\"$mine\""), memberList.body())
        assertTrue(memberList.body().contains("\"myRole\":\"RESPONDER\""), memberList.body())
        assertFalse(memberList.body().contains("\"id\":\"$other\""), memberList.body())
    }

    @Test
    fun `members read team detail with members and strangers are refused`() {
        val owner = fixtures.user(fullName = "Detail Owner")
        val team = fixtures.team(owner = owner)
        val stranger = fixtures.user()

        val detail = http.get("/api/v1/teams/$team", owner.credentials)
        val refused = http.get("/api/v1/teams/$team", stranger.credentials)
        val missing = http.get("/api/v1/teams/${UUID.randomUUID()}", Credentials.ADMIN)

        assertEquals(200, detail.statusCode(), detail.body())
        assertTrue(detail.body().contains("\"members\":[{"), detail.body())
        assertTrue(detail.body().contains("\"fullName\":\"Detail Owner\""), detail.body())
        assertEquals(403, refused.statusCode())
        assertTrue(refused.body().contains("\"code\":\"NOT_A_TEAM_MEMBER\""), refused.body())
        assertEquals(404, missing.statusCode())
        assertTrue(missing.body().contains("\"code\":\"TEAM_NOT_FOUND\""), missing.body())
    }

    @Test
    fun `the owner adds and removes a member by email`() {
        val owner = fixtures.user()
        val team = fixtures.team(owner = owner)
        val newcomer = fixtures.user(fullName = "New Comer")

        val added = http.post("/api/v1/teams/$team/members", """{"email":"${newcomer.email.uppercase()}"}""", owner.credentials)
        val again = http.post("/api/v1/teams/$team/members", """{"email":"${newcomer.email}"}""", owner.credentials)
        val unknown = http.post("/api/v1/teams/$team/members", """{"email":"nobody-${UUID.randomUUID()}@example.com"}""", owner.credentials)

        assertEquals(201, added.statusCode(), added.body())
        assertTrue(added.body().contains("\"role\":\"RESPONDER\""), added.body())
        assertEquals(TeamRole.RESPONDER, teamAccess.roleOf(newcomer.id, team))
        assertEquals(409, again.statusCode())
        assertTrue(again.body().contains("\"code\":\"ALREADY_A_MEMBER\""), again.body())
        assertEquals(404, unknown.statusCode())
        assertTrue(unknown.body().contains("\"code\":\"USER_NOT_FOUND\""), unknown.body())

        val removed = http.delete("/api/v1/teams/$team/members/${newcomer.id}", owner.credentials)
        val removedAgain = http.delete("/api/v1/teams/$team/members/${newcomer.id}", owner.credentials)
        val removeOwner = http.delete("/api/v1/teams/$team/members/${owner.id}", Credentials.ADMIN)

        assertEquals(204, removed.statusCode(), removed.body())
        assertNull(teamAccess.roleOf(newcomer.id, team))
        assertEquals(404, removedAgain.statusCode())
        assertTrue(removedAgain.body().contains("\"code\":\"MEMBER_NOT_FOUND\""), removedAgain.body())
        assertEquals(409, removeOwner.statusCode())
        assertTrue(removeOwner.body().contains("\"code\":\"CANNOT_REMOVE_OWNER\""), removeOwner.body())
    }

    @Test
    fun `responders cannot manage membership`() {
        val responder = fixtures.user()
        val team = fixtures.team()
        fixtures.member(team, responder, TeamRole.RESPONDER)
        val other = fixtures.user()

        val response = http.post("/api/v1/teams/$team/members", """{"email":"${other.email}"}""", responder.credentials)

        assertEquals(403, response.statusCode())
        assertTrue(response.body().contains("\"code\":\"NOT_A_TEAM_OWNER\""), response.body())
    }

    @Test
    fun `the administrator transfers ownership atomically`() {
        val oldOwner = fixtures.user()
        val team = fixtures.team(owner = oldOwner)
        val newOwner = fixtures.user()

        val refused = http.post("/api/v1/teams/$team/ownership", """{"userId":"${newOwner.id}"}""", oldOwner.credentials)
        val response = http.post("/api/v1/teams/$team/ownership", """{"userId":"${newOwner.id}"}""", Credentials.ADMIN)

        assertEquals(403, refused.statusCode())
        assertTrue(refused.body().contains("\"code\":\"ADMIN_REQUIRED\""), refused.body())
        assertEquals(204, response.statusCode(), response.body())
        assertEquals(TeamRole.OWNER, teamAccess.roleOf(newOwner.id, team))
        assertEquals(TeamRole.RESPONDER, teamAccess.roleOf(oldOwner.id, team))
    }
}
