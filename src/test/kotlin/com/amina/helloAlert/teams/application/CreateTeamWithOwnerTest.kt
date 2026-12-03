package com.amina.helloAlert.teams.application

import com.amina.helloAlert.teams.infrastructure.InMemoryTeamOwnerStore
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class CreateTeamWithOwnerTest {
    private val store = InMemoryTeamOwnerStore()
    private val useCase = CreateTeamWithOwner(store, PasswordHasher { "hashed:$it" })

    @Test
    fun `creates a team and its owner account together`() {
        val result =
            useCase.execute(
                CreateTeamWithOwnerCommand(
                    name = "Payments",
                    description = "Payment processing",
                    ownerEmail = "owner@example.com",
                    ownerFullName = "Taylor Owner",
                    ownerPassword = "temporary-password",
                ),
            )

        assertEquals("Payments", result.team.name)
        assertEquals("Payment processing", result.team.description)
        assertEquals("owner@example.com", result.owner.email)
        assertEquals("Taylor Owner", result.owner.fullName)
        assertEquals("OWNER", result.owner.role)
        assertEquals(1, store.countTeams())
        assertEquals(1, store.countUsers())
        assertTrue(store.storedPasswordFor("owner@example.com")!!.startsWith("hashed:"))
    }

    @Test
    fun `rejects missing required team or owner fields without creating records`() {
        assertThrows(InvalidTeamCreation::class.java) {
            useCase.execute(
                CreateTeamWithOwnerCommand(
                    name = " ",
                    description = null,
                    ownerEmail = "owner@example.com",
                    ownerFullName = "Taylor Owner",
                    ownerPassword = "temporary-password",
                ),
            )
        }

        assertEquals(0, store.countTeams())
        assertEquals(0, store.countUsers())
    }

    @Test
    fun `rejects duplicate active team names without creating another owner`() {
        val first = command(name = "Payments", ownerEmail = "first@example.com")
        useCase.execute(first)

        assertThrows(TeamAlreadyExists::class.java) {
            useCase.execute(command(name = " payments ", ownerEmail = "second@example.com"))
        }

        assertEquals(1, store.countTeams())
        assertEquals(1, store.countUsers())
    }

    @Test
    fun `rejects duplicate owner emails without creating another team`() {
        useCase.execute(command(name = "Payments", ownerEmail = "same@example.com"))

        assertThrows(OwnerAlreadyExists::class.java) {
            useCase.execute(command(name = "Identity", ownerEmail = "SAME@example.com"))
        }

        assertEquals(1, store.countTeams())
        assertEquals(1, store.countUsers())
    }

    private fun command(
        name: String,
        ownerEmail: String,
    ) = CreateTeamWithOwnerCommand(
        name = name,
        description = null,
        ownerEmail = ownerEmail,
        ownerFullName = "Taylor Owner",
        ownerPassword = "temporary-password",
    )
}
