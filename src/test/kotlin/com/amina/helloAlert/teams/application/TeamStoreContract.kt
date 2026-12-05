package com.amina.helloAlert.teams.application

import com.amina.helloAlert.identity.application.TeamAccess
import com.amina.helloAlert.identity.application.TeamRole
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.time.Instant
import java.util.UUID

/** Shared behavioural contract for every [TeamStore] implementation. */
abstract class TeamStoreContract {
    protected abstract val store: TeamStore

    /** Read side used to observe membership changes. */
    protected abstract val access: TeamAccess

    protected abstract fun givenTeam(
        name: String,
        description: String?,
    ): UUID

    protected abstract fun givenUser(fullName: String): UUID

    protected abstract fun givenMember(
        teamId: UUID,
        userId: UUID,
        role: TeamRole,
    )

    private val now = Instant.parse("2026-12-03T10:00:00Z")

    @Test
    fun `lists active teams ordered by name with owner and member count`() {
        val token = UUID.randomUUID().toString()
        val beta = givenTeam("Beta $token", null)
        val alpha = givenTeam("alpha $token", "First team")
        val owner = givenUser("Olga Owner")
        givenMember(alpha, owner, TeamRole.OWNER)
        givenMember(alpha, givenUser("Rob Responder"), TeamRole.RESPONDER)

        val listed = store.listAll().filter { it.id in setOf(alpha, beta) }

        assertEquals(listOf(alpha, beta), listed.map { it.id })
        assertEquals("First team", listed[0].description)
        assertEquals(owner, listed[0].owner?.userId)
        assertEquals("Olga Owner", listed[0].owner?.fullName)
        assertEquals(2, listed[0].memberCount)
        assertNull(listed[1].owner)
        assertEquals(0, listed[1].memberCount)
    }

    @Test
    fun `lists only the teams a user is an active member of, ordered by name`() {
        val token = UUID.randomUUID().toString()
        val beta = givenTeam("Beta $token", null)
        val alpha = givenTeam("alpha $token", "First team")
        val left = givenTeam("Left $token", null)
        givenTeam("Other $token", null)
        val user = givenUser("Mia Member")
        val owner = givenUser("Olga Owner")
        givenMember(beta, user, TeamRole.RESPONDER)
        givenMember(alpha, user, TeamRole.OWNER)
        givenMember(alpha, owner, TeamRole.RESPONDER)
        givenMember(left, user, TeamRole.RESPONDER)
        store.removeMember(left, user, now)

        val listed = store.listForMember(user)

        assertEquals(listOf(alpha, beta), listed.map { it.id })
        assertEquals(store.find(alpha), listed[0])
        assertEquals(2, listed[0].memberCount)
        assertEquals(emptyList<TeamSummary>(), store.listForMember(givenUser("Nobody")))
    }

    @Test
    fun `finds a single team and nothing for unknown ids`() {
        val team = givenTeam("Find ${UUID.randomUUID()}", "Desc")

        assertEquals(team, store.find(team)?.id)
        assertEquals("Desc", store.find(team)?.description)
        assertNull(store.find(UUID.randomUUID()))
    }

    @Test
    fun `adds a responder once`() {
        val team = givenTeam("Add ${UUID.randomUUID()}", null)
        val user = givenUser("Ada Added")

        store.addResponder(team, user, now)

        assertEquals(TeamRole.RESPONDER, access.roleOf(user, team))
        assertThrows<AlreadyAMember> { store.addResponder(team, user, now) }
    }

    @Test
    fun `removes a member who can be added again later`() {
        val team = givenTeam("Remove ${UUID.randomUUID()}", null)
        val user = givenUser("Remy Removed")
        givenMember(team, user, TeamRole.RESPONDER)

        assertTrue(store.removeMember(team, user, now))

        assertNull(access.roleOf(user, team))
        assertFalse(store.removeMember(team, user, now))
        store.addResponder(team, user, now)
        assertEquals(TeamRole.RESPONDER, access.roleOf(user, team))
    }

    @Test
    fun `transfers ownership to an existing responder`() {
        val team = givenTeam("Transfer ${UUID.randomUUID()}", null)
        val oldOwner = givenUser("Old Owner")
        val responder = givenUser("New Owner")
        givenMember(team, oldOwner, TeamRole.OWNER)
        givenMember(team, responder, TeamRole.RESPONDER)

        store.transferOwnership(team, responder, now)

        assertEquals(TeamRole.RESPONDER, access.roleOf(oldOwner, team))
        assertEquals(TeamRole.OWNER, access.roleOf(responder, team))
        assertEquals(2, store.find(team)?.memberCount)
    }

    @Test
    fun `transfers ownership to a non-member by adding them`() {
        val team = givenTeam("Outsider ${UUID.randomUUID()}", null)
        val oldOwner = givenUser("Old Owner")
        val outsider = givenUser("Outside Owner")
        givenMember(team, oldOwner, TeamRole.OWNER)

        store.transferOwnership(team, outsider, now)

        assertEquals(TeamRole.RESPONDER, access.roleOf(oldOwner, team))
        assertEquals(outsider, access.ownerOf(team)?.userId)
        assertEquals(2, store.find(team)?.memberCount)
    }
}
