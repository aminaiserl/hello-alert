package com.amina.helloAlert.notifications.infrastructure

import com.amina.helloAlert.notifications.application.Notification
import com.amina.helloAlert.notifications.application.NotificationStore
import java.time.Instant
import java.util.UUID

/** In-memory [NotificationStore] for fast unit tests in any module (see `NotificationInbox`). */
class InMemoryNotificationStore : NotificationStore {
    /** In insertion order. */
    private val notifications = mutableListOf<Notification>()

    /** Every notification ever stored, oldest first (for assertions in tests). */
    fun all(): List<Notification> = synchronized(this) { notifications.toList() }

    override fun insert(notifications: List<Notification>): Unit = synchronized(this) { this.notifications += notifications }

    override fun list(
        userId: UUID,
        unreadOnly: Boolean,
        limit: Int,
    ): List<Notification> =
        synchronized(this) {
            // A stable sort over the reversed insertion order puts the latest insert first among equal instants.
            notifications
                .asReversed()
                .filter { it.userId == userId && (!unreadOnly || it.readAt == null) }
                .sortedByDescending { it.createdAt }
                .take(limit)
        }

    override fun unreadCount(userId: UUID): Int = synchronized(this) { notifications.count { it.userId == userId && it.readAt == null } }

    override fun markRead(
        userId: UUID,
        notificationId: UUID,
        at: Instant,
    ): Boolean =
        synchronized(this) {
            val index = notifications.indexOfFirst { it.id == notificationId && it.userId == userId }
            if (index < 0) return false
            notifications[index] = notifications[index].let { it.copy(readAt = it.readAt ?: at) }
            true
        }

    override fun markAllRead(
        userId: UUID,
        at: Instant,
    ): Int =
        synchronized(this) {
            var changed = 0
            notifications.replaceAll {
                if (it.userId == userId && it.readAt == null) {
                    changed++
                    it.copy(readAt = at)
                } else {
                    it
                }
            }
            changed
        }
}
