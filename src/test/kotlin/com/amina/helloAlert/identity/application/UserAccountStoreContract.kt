package com.amina.helloAlert.identity.application

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.UUID

/** Shared behavioural contract for every [UserAccountStore] implementation. */
abstract class UserAccountStoreContract {
    protected abstract val store: UserAccountStore

    /** Read side used to observe memberships ended by deactivation. */
    protected abstract val teamAccess: TeamAccess

    /** Creates a team in which [userId] is a RESPONDER. */
    protected abstract fun givenResponderIn(userId: UUID): UUID

    protected abstract fun passwordHashOf(userId: UUID): String?

    private val now = Instant.parse("2026-12-03T10:00:00Z").truncatedTo(ChronoUnit.MILLIS)

    @Test
    fun `creates and finds an account by id and case-insensitive email`() {
        val account = account(fullName = "Carla Create")

        assertEquals(account, store.create(account, "hash-1"))

        assertEquals(account, store.findActive(account.id))
        assertEquals(account, store.findActiveByEmail(account.email.uppercase()))
        assertEquals("hash-1", passwordHashOf(account.id))
    }

    @Test
    fun `rejects a second active account with the same email`() {
        val email = "${UUID.randomUUID()}@example.com"
        store.create(account(email = email), "hash")

        assertThrows<UserAlreadyExists> { store.create(account(email = email.uppercase()), "hash") }
    }

    @Test
    fun `searches active accounts by name or email with paging`() {
        val token = UUID.randomUUID().toString().take(8)
        val bob = store.create(account(fullName = "Bob $token"), "h")
        val amy = store.create(account(fullName = "Amy $token"), "h")
        val byEmail = store.create(account(email = "${token}mail@example.com", fullName = "Zoe Email"), "h")
        val gone = store.create(account(fullName = "Gus $token"), "h")
        store.deactivate(gone.id, now)

        val firstPage = store.search(token.uppercase(), offset = 0, limit = 2)
        val secondPage = store.search(token, offset = 2, limit = 2)

        assertEquals(3, firstPage.total)
        assertEquals(listOf(amy, bob), firstPage.items)
        assertEquals(listOf(byEmail), secondPage.items)
    }

    @Test
    fun `updates the password hash of active accounts only`() {
        val account = store.create(account(), "old")

        assertTrue(store.updatePasswordHash(account.id, "new"))
        assertEquals("new", passwordHashOf(account.id))
        assertFalse(store.updatePasswordHash(UUID.randomUUID(), "new"))
    }

    @Test
    fun `deactivation hides the account, ends its memberships and frees the email`() {
        val account = store.create(account(), "hash")
        val team = givenResponderIn(account.id)

        assertTrue(store.deactivate(account.id, now))

        assertNull(store.findActive(account.id))
        assertNull(store.findActiveByEmail(account.email))
        assertNull(teamAccess.roleOf(account.id, team))
        assertFalse(store.deactivate(account.id, now))
        store.create(account(email = account.email), "hash")
    }

    private fun account(
        email: String = "${UUID.randomUUID()}@example.com",
        fullName: String = "Some User",
    ) = UserAccount(id = UUID.randomUUID(), email = email, fullName = fullName, isAdmin = false, createdAt = now)
}
