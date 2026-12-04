package com.amina.helloAlert.notifications.application

import com.amina.helloAlert.identity.application.Actor
import com.amina.helloAlert.shared.api.NotFound
import java.time.Clock
import java.time.Instant
import java.util.UUID

/** An in-app notification for one user. [readAt] is null while unread. */
data class Notification(
    val id: UUID,
    val userId: UUID,
    /** e.g. ALERT_ASSIGNED, ALERT_REMINDER, ALERT_ESCALATED, ALERT_UNROUTED. */
    val type: String,
    val title: String,
    val alertId: UUID?,
    val incidentId: UUID?,
    val createdAt: Instant,
    val readAt: Instant?,
)

data class NewNotification(
    val type: String,
    val title: String,
    val alertId: UUID? = null,
    val incidentId: UUID? = null,
)

/** Public notifications API used by other modules (alerts notify responders). No authorization. */
interface Notifier {
    /** Creates one unread notification per distinct recipient, timestamped now. */
    fun notify(
        userIds: Collection<UUID>,
        notification: NewNotification,
    ): List<Notification>
}

/** Persistence port of the notifications module. */
interface NotificationStore {
    fun insert(notifications: List<Notification>)

    /** The user's notifications, newest first (ties: latest insert first). */
    fun list(
        userId: UUID,
        unreadOnly: Boolean,
        limit: Int,
    ): List<Notification>

    fun unreadCount(userId: UUID): Int

    /** Marks the notification read (keeping an earlier read time). False if the user has no such notification. */
    fun markRead(
        userId: UUID,
        notificationId: UUID,
        at: Instant,
    ): Boolean

    /** Marks every unread notification of the user read; returns how many changed. */
    fun markAllRead(
        userId: UUID,
        at: Instant,
    ): Int
}

data class InboxView(
    val unreadCount: Int,
    val items: List<Notification>,
)

/** The per-user in-app inbox. Every authenticated user reads and marks only their own notifications. */
class NotificationInbox(
    private val store: NotificationStore,
    private val clock: Clock,
) : Notifier {
    override fun notify(
        userIds: Collection<UUID>,
        notification: NewNotification,
    ): List<Notification> {
        val now = clock.instant()
        val title = notification.title.take(MAX_TITLE_LENGTH)
        val created =
            userIds.distinct().map {
                Notification(UUID.randomUUID(), it, notification.type, title, notification.alertId, notification.incidentId, now, null)
            }
        if (created.isNotEmpty()) store.insert(created)
        return created
    }

    fun list(
        actor: Actor,
        unreadOnly: Boolean,
    ): InboxView = InboxView(store.unreadCount(actor.userId), store.list(actor.userId, unreadOnly, LIST_LIMIT))

    fun unreadCount(actor: Actor): Int = store.unreadCount(actor.userId)

    fun markRead(
        actor: Actor,
        notificationId: UUID,
    ) {
        if (!store.markRead(actor.userId, notificationId, clock.instant())) throw NotificationNotFound()
    }

    fun markAllRead(actor: Actor) {
        store.markAllRead(actor.userId, clock.instant())
    }

    companion object {
        const val MAX_TITLE_LENGTH = 300
        const val LIST_LIMIT = 50
    }
}

class NotificationNotFound : NotFound("NOTIFICATION_NOT_FOUND", "No such notification was found")
