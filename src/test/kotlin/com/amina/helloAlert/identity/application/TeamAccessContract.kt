package com.amina.helloAlert.identity.application

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.util.UUID

/** Shared behavioural contract for every [TeamAccess] implementation. */
abstract class TeamAccessContract {
    protected abstract val access: TeamAccess

    protected abstract fun givenTeam(name: String): UUID

    protected abstract fun givenMember(
        teamId: UUID,
        fullName: String,
        role: TeamRole,
    ): UUID

    protected abstract fun givenMemberRemoved(
        teamId: UUID,
        userId: UUID,
    )

    @Test
    fun `reports the role of an active member and null for strangers`() {
        val team = givenTeam("Access ${UUID.randomUUID()}")
        val owner = givenMember(team, "Olive Owner", TeamRole.OWNER)
        val responder = givenMember(team, "Rae Responder", TeamRole.RESPONDER)

        assertEquals(TeamRole.OWNER, access.roleOf(owner, team))
        assertEquals(TeamRole.RESPONDER, access.roleOf(responder, team))
        assertNull(access.roleOf(UUID.randomUUID(), team))
    }

    @Test
    fun `lists members ordered by name and finds the owner`() {
        val team = givenTeam("Members ${UUID.randomUUID()}")
        givenMember(team, "Zed Responder", TeamRole.RESPONDER)
        val owner = givenMember(team, "Ann Owner", TeamRole.OWNER)

        assertEquals(listOf("Ann Owner", "Zed Responder"), access.membersOf(team).map { it.fullName })
        assertEquals(owner, access.ownerOf(team)?.userId)
    }

    @Test
    fun `lists the teams of a user`() {
        val first = givenTeam("A-${UUID.randomUUID()}")
        val user = givenMember(first, "Multi Team", TeamRole.OWNER)
        val second = givenTeam("B-${UUID.randomUUID()}")
        addExisting(second, user, TeamRole.RESPONDER)

        val teams = access.teamsOf(user)

        assertEquals(listOf(first, second), teams.map { it.teamId })
        assertEquals(listOf(TeamRole.OWNER, TeamRole.RESPONDER), teams.map { it.role })
    }

    @Test
    fun `removed memberships grant no access`() {
        val team = givenTeam("Removed ${UUID.randomUUID()}")
        val user = givenMember(team, "Gone Member", TeamRole.RESPONDER)

        givenMemberRemoved(team, user)

        assertNull(access.roleOf(user, team))
        assertTrue(access.membersOf(team).none { it.userId == user })
    }

    @Test
    fun `knows whether a team exists`() {
        assertTrue(access.teamExists(givenTeam("Exists ${UUID.randomUUID()}")))
        assertFalse(access.teamExists(UUID.randomUUID()))
    }

    protected abstract fun addExisting(
        teamId: UUID,
        userId: UUID,
        role: TeamRole,
    )
}
