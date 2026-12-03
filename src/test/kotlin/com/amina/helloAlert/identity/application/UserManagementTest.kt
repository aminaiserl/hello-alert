package com.amina.helloAlert.identity.application

import com.amina.helloAlert.identity.infrastructure.InMemoryTeamAccess
import com.amina.helloAlert.identity.infrastructure.InMemoryUsers
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import java.util.UUID

class UserManagementTest {
    private val clock = Clock.fixed(Instant.parse("2026-12-03T10:00:00Z"), ZoneOffset.UTC)
    private val teamAccess = InMemoryTeamAccess()
    private val users = InMemoryUsers(teamAccess)
    private val management = UserManagement(users, PasswordHasher { "hashed:$it" }, TeamAuthorization(teamAccess), teamAccess, clock)
    private val admin = Actor(users.add(email = "admin", fullName = "Admin", isAdmin = true), "admin", "Admin", isAdmin = true)
    private val nonAdmin = Actor(UUID.randomUUID(), "user@example.com", "User", isAdmin = false)

    @Test
    fun `admin creates a user with a normalized email and hashed password`() {
        val created = management.create(admin, CreateUserCommand(" Kim@Example.COM ", " Kim Lee ", "initial-pw"))

        assertEquals("kim@example.com", created.email)
        assertEquals("Kim Lee", created.fullName)
        assertFalse(created.isAdmin)
        assertEquals(clock.instant(), created.createdAt)
        assertEquals("hashed:initial-pw", users.passwordHashOf(created.id))
    }

    @Test
    fun `rejects invalid user details`() {
        listOf(
            CreateUserCommand("not-an-email", "Name", "pw"),
            CreateUserCommand("a@example.com", " ", "pw"),
            CreateUserCommand("a@example.com", "Name", " "),
        ).forEach { command ->
            assertEquals("INVALID_USER", assertThrows<InvalidUser> { management.create(admin, command) }.code)
        }
    }

    @Test
    fun `rejects a duplicate email`() {
        management.create(admin, CreateUserCommand("dup@example.com", "One", "pw"))

        val error = assertThrows<UserAlreadyExists> { management.create(admin, CreateUserCommand("DUP@example.com", "Two", "pw")) }

        assertEquals("USER_ALREADY_EXISTS", error.code)
    }

    @Test
    fun `lists users page by page`() {
        repeat(3) { management.create(admin, CreateUserCommand("p$it@example.com", "Paged $it", "pw")) }

        val page = management.list(admin, query = "paged", page = 1, size = 2)

        assertEquals(listOf("Paged 2"), page.items.map { it.fullName })
        assertEquals(3, page.total)
        assertEquals(1, page.page)
        assertEquals(2, page.size)
    }

    @Test
    fun `rejects invalid paging`() {
        assertThrows<InvalidPage> { management.list(admin, null, page = -1, size = 10) }
        assertThrows<InvalidPage> { management.list(admin, null, page = 0, size = 0) }
        assertThrows<InvalidPage> { management.list(admin, null, page = 0, size = 101) }
    }

    @Test
    fun `admin resets a password`() {
        val user = management.create(admin, CreateUserCommand("reset@example.com", "Reset Me", "old"))

        management.resetPassword(admin, user.id, "new-password")

        assertEquals("hashed:new-password", users.passwordHashOf(user.id))
        assertThrows<InvalidPassword> { management.resetPassword(admin, user.id, " ") }
        assertThrows<UserNotFound> { management.resetPassword(admin, UUID.randomUUID(), "pw") }
    }

    @Test
    fun `admin deactivates a user and ends their memberships`() {
        val user = management.create(admin, CreateUserCommand("bye@example.com", "Bye User", "pw"))
        val team = teamAccess.addTeam()
        teamAccess.addMember(team, TeamRole.RESPONDER, userId = user.id)

        management.deactivate(admin, user.id)

        assertNull(users.find(user.id))
        assertNull(teamAccess.roleOf(user.id, team))
        assertThrows<UserNotFound> { management.deactivate(admin, user.id) }
    }

    @Test
    fun `cannot deactivate the administrator or a team owner`() {
        val owner = management.create(admin, CreateUserCommand("owner@example.com", "Owner", "pw"))
        teamAccess.addMember(teamAccess.addTeam(), TeamRole.OWNER, userId = owner.id)

        assertEquals(
            "CANNOT_DEACTIVATE_ADMINISTRATOR",
            assertThrows<CannotDeactivateAdministrator> { management.deactivate(admin, admin.userId) }.code,
        )
        assertEquals("USER_OWNS_TEAMS", assertThrows<UserOwnsTeams> { management.deactivate(admin, owner.id) }.code)
    }

    @Test
    fun `only the administrator manages users`() {
        val someone = users.add(email = "x@example.com", fullName = "X")

        assertThrows<AdministratorRequired> { management.create(nonAdmin, CreateUserCommand("n@example.com", "N", "pw")) }
        assertThrows<AdministratorRequired> { management.list(nonAdmin, null, 0, 20) }
        assertThrows<AdministratorRequired> { management.resetPassword(nonAdmin, someone, "pw") }
        assertThrows<AdministratorRequired> { management.deactivate(nonAdmin, someone) }
    }
}
