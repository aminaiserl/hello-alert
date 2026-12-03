package com.amina.helloAlert.teams.application

import com.amina.helloAlert.identity.application.Actor
import com.amina.helloAlert.identity.application.AdministratorRequired
import com.amina.helloAlert.identity.application.PasswordHasher
import com.amina.helloAlert.identity.application.TeamAuthorization
import com.amina.helloAlert.identity.infrastructure.InMemoryTeamAccess
import com.amina.helloAlert.teams.infrastructure.InMemoryTeamOwnerStore
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import java.util.UUID

class CreateTeamWithOwnerTest {
    private val store = InMemoryTeamOwnerStore()
    private val clock = Clock.fixed(Instant.parse("2026-12-03T10:00:00Z"), ZoneOffset.UTC)
    private val useCase =
        CreateTeamWithOwner(store, PasswordHasher { "hashed:$it" }, TeamAuthorization(InMemoryTeamAccess()), clock)
    private val admin = Actor(UUID.randomUUID(), "admin", "Admin", isAdmin = true)

    @Test
    fun `creates a team and its owner account together`() {
        val result =
            useCase.execute(
                admin,
                CreateTeamWithOwnerCommand(
                    name = " Payments ",
                    description = "Payment processing",
                    owner = NewOwner(email = " Owner@Example.com ", fullName = "Taylor Owner", password = "temporary-password"),
                ),
            )

        assertEquals("Payments", result.team.name)
        assertEquals("Payment processing", result.team.description)
        assertEquals(clock.instant(), result.team.createdAt)
        assertEquals("owner@example.com", result.owner.email)
        assertEquals("Taylor Owner", result.owner.fullName)
        assertEquals("OWNER", result.owner.role)
        assertEquals(1, store.countTeams())
        assertEquals(1, store.countUsers())
        assertTrue(store.storedPasswordFor("owner@example.com")!!.startsWith("hashed:"))
    }

    @Test
    fun `creates a team owned by an existing user`() {
        val userId = store.addUser("existing@example.com", "Existing Owner")

        val result = useCase.execute(admin, CreateTeamWithOwnerCommand("Search", null, ExistingOwner(userId)))

        assertEquals(userId, result.owner.id)
        assertEquals(userId, store.ownerOf(result.team.id))
        assertEquals(1, store.countUsers())
    }

    @Test
    fun `only the administrator creates teams`() {
        val owner = Actor(UUID.randomUUID(), "owner@example.com", "Owner", isAdmin = false)

        assertThrows<AdministratorRequired> { useCase.execute(owner, command(name = "Payments", ownerEmail = "o@example.com")) }

        assertEquals(0, store.countTeams())
    }

    @Test
    fun `rejects missing required team or owner fields without creating records`() {
        listOf(
            command(name = " ", ownerEmail = "owner@example.com"),
            command(name = "Payments", ownerEmail = "not-an-email"),
            CreateTeamWithOwnerCommand("Payments", null, NewOwner("owner@example.com", " ", "pw")),
            CreateTeamWithOwnerCommand("Payments", null, NewOwner("owner@example.com", "Owner", " ")),
        ).forEach { command ->
            val error = assertThrows<InvalidTeamCreation> { useCase.execute(admin, command) }
            assertEquals("INVALID_TEAM_OR_OWNER", error.code)
        }

        assertEquals(0, store.countTeams())
        assertEquals(0, store.countUsers())
    }

    @Test
    fun `rejects an unknown existing owner`() {
        val error =
            assertThrows<OwnerNotFound> {
                useCase.execute(admin, CreateTeamWithOwnerCommand("Payments", null, ExistingOwner(UUID.randomUUID())))
            }

        assertEquals("OWNER_NOT_FOUND", error.code)
        assertEquals(0, store.countTeams())
    }

    @Test
    fun `rejects duplicate active team names without creating another owner`() {
        useCase.execute(admin, command(name = "Payments", ownerEmail = "first@example.com"))

        val error =
            assertThrows<TeamAlreadyExists> {
                useCase.execute(admin, command(name = " payments ", ownerEmail = "second@example.com"))
            }

        assertEquals("TEAM_ALREADY_EXISTS", error.code)
        assertEquals(1, store.countTeams())
        assertEquals(1, store.countUsers())
    }

    @Test
    fun `rejects duplicate owner emails without creating another team`() {
        useCase.execute(admin, command(name = "Payments", ownerEmail = "same@example.com"))

        val error =
            assertThrows<OwnerAlreadyExists> {
                useCase.execute(admin, command(name = "Identity", ownerEmail = "SAME@example.com"))
            }

        assertEquals("OWNER_ALREADY_EXISTS", error.code)
        assertEquals(1, store.countTeams())
        assertEquals(1, store.countUsers())
    }

    private fun command(
        name: String,
        ownerEmail: String,
    ) = CreateTeamWithOwnerCommand(
        name = name,
        description = null,
        owner = NewOwner(email = ownerEmail, fullName = "Taylor Owner", password = "temporary-password"),
    )
}
