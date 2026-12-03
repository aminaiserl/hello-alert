package com.amina.helloAlert.teams.application

import com.amina.helloAlert.identity.application.Actor
import com.amina.helloAlert.identity.application.AdministratorRequired
import com.amina.helloAlert.identity.application.NotATeamOwner
import com.amina.helloAlert.identity.application.TeamAuthorization
import com.amina.helloAlert.identity.application.TeamNotFound
import com.amina.helloAlert.identity.application.TeamRole
import com.amina.helloAlert.identity.application.UserNotFound
import com.amina.helloAlert.identity.infrastructure.InMemoryTeamAccess
import com.amina.helloAlert.identity.infrastructure.InMemoryUsers
import com.amina.helloAlert.teams.infrastructure.InMemoryTeamStore
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import java.util.UUID

class TeamMembershipTest {
    private val access = InMemoryTeamAccess()
    private val users = InMemoryUsers(access)
    private val store = InMemoryTeamStore(access, users)
    private val clock = Clock.fixed(Instant.parse("2026-12-03T10:00:00Z"), ZoneOffset.UTC)
    private val membership = TeamMembership(store, users, access, TeamAuthorization(access), clock)

    private val team = store.addTeam("Payments")
    private val owner = member("owner@example.com", "Olive Owner", TeamRole.OWNER)
    private val responder = member("resp@example.com", "Rae Responder", TeamRole.RESPONDER)
    private val outsiderId = users.add(email = "out@example.com", fullName = "Otto Outsider")
    private val admin = Actor(UUID.randomUUID(), "admin", "Admin", isAdmin = true)

    @Test
    fun `the owner adds an existing user by email as responder`() {
        val added = membership.addMember(owner, team, " OUT@example.com ")

        assertEquals(outsiderId, added.userId)
        assertEquals(TeamRole.RESPONDER, added.role)
        assertEquals(TeamRole.RESPONDER, access.roleOf(outsiderId, team))
    }

    @Test
    fun `adding reports unknown users and existing members`() {
        assertEquals("USER_NOT_FOUND", assertThrows<UserNotFound> { membership.addMember(admin, team, "nobody@example.com") }.code)
        assertEquals("ALREADY_A_MEMBER", assertThrows<AlreadyAMember> { membership.addMember(admin, team, "resp@example.com") }.code)
    }

    @Test
    fun `responders cannot manage membership`() {
        assertThrows<NotATeamOwner> { membership.addMember(responder, team, "out@example.com") }
        assertThrows<NotATeamOwner> { membership.removeMember(responder, team, owner.userId) }
    }

    @Test
    fun `the owner removes a responder but never the owner`() {
        membership.removeMember(owner, team, responder.userId)

        assertNull(access.roleOf(responder.userId, team))
        assertEquals("CANNOT_REMOVE_OWNER", assertThrows<CannotRemoveOwner> { membership.removeMember(admin, team, owner.userId) }.code)
        assertEquals("MEMBER_NOT_FOUND", assertThrows<MemberNotFound> { membership.removeMember(admin, team, outsiderId) }.code)
    }

    @Test
    fun `the administrator transfers ownership and the old owner becomes responder`() {
        membership.transferOwnership(admin, team, outsiderId)

        assertEquals(TeamRole.OWNER, access.roleOf(outsiderId, team))
        assertEquals(TeamRole.RESPONDER, access.roleOf(owner.userId, team))
    }

    @Test
    fun `transferring to the current owner changes nothing`() {
        membership.transferOwnership(admin, team, owner.userId)

        assertEquals(TeamRole.OWNER, access.roleOf(owner.userId, team))
        assertEquals(2, access.membersOf(team).size)
    }

    @Test
    fun `only the administrator transfers ownership, to an active user of an existing team`() {
        assertThrows<AdministratorRequired> { membership.transferOwnership(owner, team, responder.userId) }
        assertThrows<UserNotFound> { membership.transferOwnership(admin, team, UUID.randomUUID()) }
        assertThrows<TeamNotFound> { membership.transferOwnership(admin, UUID.randomUUID(), outsiderId) }
    }

    private fun member(
        email: String,
        fullName: String,
        role: TeamRole,
    ): Actor {
        val id = users.add(email = email, fullName = fullName)
        access.addMember(team, role, userId = id, email = email, fullName = fullName)
        return Actor(id, email, fullName, isAdmin = false)
    }
}
