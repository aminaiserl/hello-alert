package com.amina.helloAlert.identity.application

import com.amina.helloAlert.identity.infrastructure.InMemoryTeamAccess
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertDoesNotThrow
import org.junit.jupiter.api.assertThrows
import java.util.UUID

class TeamAuthorizationTest {
    private val access = InMemoryTeamAccess()
    private val authorization = TeamAuthorization(access)
    private val team = access.addTeam()
    private val owner = actor(access.addMember(team, TeamRole.OWNER))
    private val responder = actor(access.addMember(team, TeamRole.RESPONDER))
    private val stranger = actor(UUID.randomUUID())
    private val admin = actor(UUID.randomUUID(), isAdmin = true)

    @Test
    fun `members pass the member check and strangers do not`() {
        assertDoesNotThrow { authorization.requireMember(owner, team) }
        assertDoesNotThrow { authorization.requireMember(responder, team) }
        assertThrows<NotATeamMember> { authorization.requireMember(stranger, team) }
    }

    @Test
    fun `only the owner passes the owner check`() {
        assertDoesNotThrow { authorization.requireOwner(owner, team) }
        assertThrows<NotATeamOwner> { authorization.requireOwner(responder, team) }
    }

    @Test
    fun `the administrator may act on any team`() {
        assertDoesNotThrow { authorization.requireOwner(admin, team) }
        assertDoesNotThrow { authorization.requireAdmin(admin) }
        assertThrows<AdministratorRequired> { authorization.requireAdmin(owner) }
    }

    @Test
    fun `unknown teams are reported as not found`() {
        assertThrows<TeamNotFound> { authorization.requireMember(admin, UUID.randomUUID()) }
    }

    private fun actor(
        id: UUID,
        isAdmin: Boolean = false,
    ) = Actor(id, "$id@example.com", "User", isAdmin)
}
