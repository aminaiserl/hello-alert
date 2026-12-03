package com.amina.helloAlert.identity.application

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import java.util.UUID

/** Shared behavioural contract for every [UserDirectory] implementation. */
abstract class UserDirectoryContract {
    protected abstract val directory: UserDirectory

    protected abstract fun givenUser(
        email: String,
        fullName: String,
    ): UUID

    protected abstract fun givenDeactivated(userId: UUID)

    @Test
    fun `finds an active user`() {
        val email = "${UUID.randomUUID()}@example.com"
        val id = givenUser(email, "Dana Directory")

        assertEquals(UserSummary(id, email, "Dana Directory"), directory.find(id))
    }

    @Test
    fun `does not find unknown or deactivated users`() {
        val id = givenUser("${UUID.randomUUID()}@example.com", "Gone Soon")
        givenDeactivated(id)

        assertNull(directory.find(id))
        assertNull(directory.find(UUID.randomUUID()))
    }

    @Test
    fun `finds all requested active users ordered by name and skips the rest`() {
        val zed = givenUser("${UUID.randomUUID()}@example.com", "Zed Many")
        val amy = givenUser("${UUID.randomUUID()}@example.com", "Amy Many")
        val gone = givenUser("${UUID.randomUUID()}@example.com", "Gone Many")
        givenDeactivated(gone)

        val found = directory.findAll(listOf(zed, gone, UUID.randomUUID(), amy))

        assertEquals(listOf(amy, zed), found.map { it.id })
        assertEquals(emptyList<UserSummary>(), directory.findAll(emptyList()))
    }
}
