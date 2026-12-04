package com.amina.helloAlert.notifications.infrastructure

import com.amina.helloAlert.notifications.application.Notification
import com.amina.helloAlert.notifications.application.NotificationStore
import org.jooq.DSLContext
import org.jooq.Record
import org.springframework.stereotype.Repository
import java.sql.Timestamp
import java.time.Instant
import java.util.UUID

/** PostgreSQL [NotificationStore] (table from `V501__notifications_inbox.sql`). */
@Repository
class JooqNotificationStore(
    private val dsl: DSLContext,
) : NotificationStore {
    override fun insert(notifications: List<Notification>) {
        notifications.forEach {
            dsl.execute(
                """
                INSERT INTO notifications (id, user_id, type, title, alert_id, incident_id, created_at, read_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                """.trimIndent(),
                it.id,
                it.userId,
                it.type,
                it.title,
                it.alertId,
                it.incidentId,
                Timestamp.from(it.createdAt),
                it.readAt?.let(Timestamp::from),
            )
        }
    }

    override fun list(
        userId: UUID,
        unreadOnly: Boolean,
        limit: Int,
    ): List<Notification> =
        dsl
            .fetch(
                """
                SELECT id, user_id, type, title, alert_id, incident_id, created_at, read_at FROM notifications
                WHERE user_id = ? AND (? = FALSE OR read_at IS NULL)
                ORDER BY created_at DESC, seq DESC
                LIMIT ?
                """.trimIndent(),
                userId,
                unreadOnly,
                limit,
            ).map(::toNotification)

    override fun unreadCount(userId: UUID): Int =
        dsl.fetchValue("SELECT COUNT(*) FROM notifications WHERE user_id = ? AND read_at IS NULL", userId).let {
            (it as Number).toInt()
        }

    override fun markRead(
        userId: UUID,
        notificationId: UUID,
        at: Instant,
    ): Boolean =
        dsl.execute(
            "UPDATE notifications SET read_at = COALESCE(read_at, ?) WHERE id = ? AND user_id = ?",
            Timestamp.from(at),
            notificationId,
            userId,
        ) == 1

    override fun markAllRead(
        userId: UUID,
        at: Instant,
    ): Int = dsl.execute("UPDATE notifications SET read_at = ? WHERE user_id = ? AND read_at IS NULL", Timestamp.from(at), userId)

    private fun toNotification(record: Record) =
        Notification(
            id = record.get("id", UUID::class.java),
            userId = record.get("user_id", UUID::class.java),
            type = record.get("type", String::class.java),
            title = record.get("title", String::class.java),
            alertId = record.get("alert_id", UUID::class.java),
            incidentId = record.get("incident_id", UUID::class.java),
            createdAt = record.get("created_at", Timestamp::class.java).toInstant(),
            readAt = record.get("read_at", Timestamp::class.java)?.toInstant(),
        )
}
