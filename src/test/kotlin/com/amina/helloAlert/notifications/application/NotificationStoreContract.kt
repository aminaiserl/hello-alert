package com.amina.helloAlert.notifications.application

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.Instant
import java.util.UUID

/** Shared behavioural contract for every [NotificationStore] implementation. */
abstract class NotificationStoreContract {
    protected abstract val store: NotificationStore

    protected abstract fun givenUser(): UUID

    private val at = Instant.parse("2026-12-04T10:00:00Z")

    private fun notification(
        userId: UUID,
        title: String = "Alert",
        createdAt: Instant = at,
        alertId: UUID? = UUID.randomUUID(),
        incidentId: UUID? = null,
    ) = Notification(UUID.randomUUID(), userId, "ALERT_ASSIGNED", title, alertId, incidentId, createdAt, null)

    @Test
    fun `lists a user's notifications newest first`() {
        val user = givenUser()
        val first = notification(user, "first", at)
        val second = notification(user, "second", at.plusSeconds(60), alertId = null, incidentId = UUID.randomUUID())
        val sameInstant = notification(user, "same instant", at.plusSeconds(60))
        store.insert(listOf(first, second))
        store.insert(listOf(sameInstant))
        store.insert(listOf(notification(givenUser())))

        assertEquals(listOf(sameInstant, second, first), store.list(user, unreadOnly = false, limit = 10))
        assertEquals(listOf(sameInstant), store.list(user, unreadOnly = false, limit = 1))
    }

    @Test
    fun `counts unread notifications and marks one read`() {
        val user = givenUser()
        val first = notification(user)
        val second = notification(user, createdAt = at.plusSeconds(1))
        store.insert(listOf(first, second))
        assertEquals(2, store.unreadCount(user))

        assertTrue(store.markRead(user, first.id, at.plusSeconds(5)))
        assertTrue(store.markRead(user, first.id, at.plusSeconds(9)))

        assertEquals(1, store.unreadCount(user))
        assertEquals(listOf(second), store.list(user, unreadOnly = true, limit = 10))
        assertEquals(at.plusSeconds(5), store.list(user, unreadOnly = false, limit = 10).last().readAt)
    }

    @Test
    fun `cannot mark another user's or an unknown notification`() {
        val user = givenUser()
        val other = notification(givenUser())
        store.insert(listOf(other))

        assertFalse(store.markRead(user, other.id, at))
        assertFalse(store.markRead(user, UUID.randomUUID(), at))
        assertEquals(1, store.unreadCount(other.userId))
    }

    @Test
    fun `marks all of a user's notifications read`() {
        val user = givenUser()
        val other = givenUser()
        store.insert(listOf(notification(user), notification(user), notification(other)))

        assertEquals(2, store.markAllRead(user, at))
        assertEquals(0, store.markAllRead(user, at))

        assertEquals(0, store.unreadCount(user))
        assertEquals(1, store.unreadCount(other))
    }
}
