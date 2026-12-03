package com.amina.helloAlert.teams.application

import com.amina.helloAlert.teams.domain.OwnerAccount
import com.amina.helloAlert.teams.domain.Team
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.UUID

/** Shared behavioural contract for every [TeamOwnerStore] implementation. */
abstract class TeamOwnerStoreContract {
    protected abstract val store: TeamOwnerStore

    protected abstract fun givenUser(
        email: String,
        fullName: String,
    ): UUID

    protected abstract fun givenDeactivatedUser(email: String): UUID

    protected abstract fun activeTeamNamed(name: String): Boolean

    protected abstract fun activeUserWithEmail(email: String): Boolean

    protected abstract fun ownerOf(teamId: UUID): UUID?

    private val now = Instant.parse("2026-12-03T10:00:00Z").truncatedTo(ChronoUnit.MILLIS)

    @Test
    fun `creates a team and its new owner together`() {
        val team = team("Create ${UUID.randomUUID()}")
        val owner = owner(email = "${UUID.randomUUID()}@example.com")

        val created = store.createAtomically(team, owner, "hash")

        assertEquals(team, created.team)
        assertEquals(owner, created.owner)
        assertTrue(activeTeamNamed(team.name))
        assertTrue(activeUserWithEmail(owner.email))
        assertEquals(owner.id, ownerOf(team.id))
    }

    @Test
    fun `rejects a duplicate team name case-insensitively without creating the owner`() {
        val name = "Duplicate ${UUID.randomUUID()}"
        store.createAtomically(team(name), owner(email = "${UUID.randomUUID()}@example.com"), "hash")
        val secondOwner = owner(email = "${UUID.randomUUID()}@example.com")

        assertThrows<TeamAlreadyExists> { store.createAtomically(team(name.uppercase()), secondOwner, "hash") }

        assertFalse(activeUserWithEmail(secondOwner.email))
    }

    @Test
    fun `rejects a duplicate owner email without creating the team`() {
        val email = "${UUID.randomUUID()}@example.com"
        store.createAtomically(team("First ${UUID.randomUUID()}"), owner(email = email), "hash")
        val second = team("Second ${UUID.randomUUID()}")

        assertThrows<OwnerAlreadyExists> { store.createAtomically(second, owner(email = email), "hash") }

        assertFalse(activeTeamNamed(second.name))
    }

    @Test
    fun `creates a team owned by an existing user`() {
        val email = "${UUID.randomUUID()}@example.com"
        val userId = givenUser(email, "Existing Owner")
        val team = team("Existing ${UUID.randomUUID()}", ownerId = userId)

        val created = store.createWithExistingOwner(team)

        assertEquals(team, created.team)
        assertEquals(userId, created.owner.id)
        assertEquals(email, created.owner.email)
        assertEquals("Existing Owner", created.owner.fullName)
        assertEquals(userId, ownerOf(team.id))
    }

    @Test
    fun `rejects an unknown or deactivated existing owner without creating the team`() {
        val deactivated = givenDeactivatedUser("${UUID.randomUUID()}@example.com")
        listOf(UUID.randomUUID(), deactivated).forEach { ownerId ->
            val team = team("Orphan ${UUID.randomUUID()}", ownerId = ownerId)

            assertThrows<OwnerNotFound> { store.createWithExistingOwner(team) }

            assertFalse(activeTeamNamed(team.name))
        }
    }

    @Test
    fun `rejects a duplicate team name for an existing owner`() {
        val name = "Taken ${UUID.randomUUID()}"
        val userId = givenUser("${UUID.randomUUID()}@example.com", "Some Owner")
        store.createWithExistingOwner(team(name, ownerId = userId))

        assertThrows<TeamAlreadyExists> { store.createWithExistingOwner(team(name.lowercase(), ownerId = userId)) }
    }

    private fun team(
        name: String,
        ownerId: UUID = UUID.randomUUID(),
    ) = Team(id = UUID.randomUUID(), name = name, description = "About $name", ownerId = ownerId, createdAt = now)

    private fun owner(email: String) = OwnerAccount(id = UUID.randomUUID(), email = email, fullName = "New Owner", createdAt = now)
}
