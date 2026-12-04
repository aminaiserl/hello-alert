package com.amina.helloAlert.notifications.application

import com.amina.helloAlert.identity.application.Actor
import com.amina.helloAlert.notifications.infrastructure.InMemoryNotificationStore
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import java.util.UUID

class NotificationInboxTest {
    private val now = Instant.parse("2026-12-04T10:00:00Z")
    private val inbox = NotificationInbox(InMemoryNotificationStore(), Clock.fixed(now, ZoneOffset.UTC))
    private val alice = actor()
    private val bob = actor()

    private fun actor() = UUID.randomUUID().let { Actor(it, "$it@example.com", "User", false) }

    @Test
    fun `notifies every recipient once and each sees only their own inbox`() {
        val alertId = UUID.randomUUID()

        val sent =
            inbox.notify(
                listOf(alice.userId, bob.userId, alice.userId),
                NewNotification("ALERT_ASSIGNED", "SEV1 Checkout: down", alertId),
            )

        assertEquals(2, sent.size)
        val view = inbox.list(alice, unreadOnly = false)
        assertEquals(1, view.unreadCount)
        assertEquals(listOf("SEV1 Checkout: down"), view.items.map { it.title })
        assertEquals(alertId, view.items.single().alertId)
        assertEquals(now, view.items.single().createdAt)
        assertEquals(1, inbox.unreadCount(bob))
    }

    @Test
    fun `cuts long titles`() {
        inbox.notify(listOf(alice.userId), NewNotification("ALERT_ASSIGNED", "x".repeat(400)))

        assertEquals(
            NotificationInbox.MAX_TITLE_LENGTH,
            inbox
                .list(alice, false)
                .items
                .single()
                .title.length,
        )
    }

    @Test
    fun `marks one or all notifications read`() {
        inbox.notify(listOf(alice.userId), NewNotification("ALERT_ASSIGNED", "one"))
        inbox.notify(listOf(alice.userId), NewNotification("ALERT_REMINDER", "two"))
        val first = inbox.list(alice, false).items.last()

        inbox.markRead(alice, first.id)

        assertEquals(listOf("two"), inbox.list(alice, unreadOnly = true).items.map { it.title })
        assertEquals(
            now,
            inbox
                .list(alice, false)
                .items
                .last()
                .readAt,
        )
        inbox.markAllRead(alice)
        assertEquals(0, inbox.unreadCount(alice))
    }

    @Test
    fun `cannot mark someone else's notification`() {
        inbox.notify(listOf(bob.userId), NewNotification("ALERT_ASSIGNED", "bob's"))
        val bobs = inbox.list(bob, false).items.single()

        val error = assertThrows<NotificationNotFound> { inbox.markRead(alice, bobs.id) }

        assertEquals("NOTIFICATION_NOT_FOUND", error.code)
        assertEquals(1, inbox.unreadCount(bob))
    }
}
