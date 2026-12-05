package com.amina.helloAlert.teams.application

import com.amina.helloAlert.identity.application.Actor
import com.amina.helloAlert.identity.application.NotATeamMember
import com.amina.helloAlert.identity.application.TeamAuthorization
import com.amina.helloAlert.identity.application.TeamNotFound
import com.amina.helloAlert.identity.application.TeamRole
import com.amina.helloAlert.identity.infrastructure.InMemoryTeamAccess
import com.amina.helloAlert.identity.infrastructure.InMemoryUsers
import com.amina.helloAlert.teams.infrastructure.InMemoryTeamStore
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.util.UUID

class TeamQueriesTest {
    private val access = InMemoryTeamAccess()
    private val users = InMemoryUsers(access)
    private val store = InMemoryTeamStore(access, users)
    private val queries = TeamQueries(store, access, TeamAuthorization(access))

    private val payments = store.addTeam("Payments", "Money")
    private val search = store.addTeam("Search")
    private val userId = users.add(email = "u@example.com", fullName = "Uma User")
    private val user = Actor(userId, "u@example.com", "Uma User", isAdmin = false)
    private val admin = Actor(UUID.randomUUID(), "admin", "Admin", isAdmin = true)

    init {
        access.addMember(payments, TeamRole.RESPONDER, userId = userId, email = user.email, fullName = user.fullName)
    }

    @Test
    fun `the administrator lists every team`() {
        val teams = queries.list(admin)

        assertEquals(listOf("Payments", "Search"), teams.map { it.team.name })
        assertNull(teams.first().myRole)
    }

    @Test
    fun `other users list only their own teams with their role`() {
        val teams = queries.list(user)

        assertEquals(listOf(payments), teams.map { it.team.id })
        assertEquals(TeamRole.RESPONDER, teams.single().myRole)
    }

    @Test
    fun `users without a team list nothing`() {
        val loner = Actor(users.add(email = "l@example.com", fullName = "Lou Loner"), "l@example.com", "Lou Loner", false)

        assertEquals(emptyList<TeamListItem>(), queries.list(loner))
    }

    @Test
    fun `members see team detail with members`() {
        val detail = queries.get(user, payments)

        assertEquals("Money", detail.team.description)
        assertEquals(listOf("Uma User"), detail.members.map { it.fullName })
        assertEquals(TeamRole.RESPONDER, detail.myRole)
    }

    @Test
    fun `non-members cannot see a team and unknown teams are not found`() {
        assertThrows<NotATeamMember> { queries.get(user, search) }
        assertThrows<TeamNotFound> { queries.get(admin, UUID.randomUUID()) }
    }
}
