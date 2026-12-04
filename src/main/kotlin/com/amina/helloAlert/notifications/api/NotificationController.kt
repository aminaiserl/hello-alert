package com.amina.helloAlert.notifications.api

import com.amina.helloAlert.identity.application.CurrentActor
import com.amina.helloAlert.notifications.application.InboxView
import com.amina.helloAlert.notifications.application.Notification
import com.amina.helloAlert.notifications.application.NotificationInbox
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.security.SecurityRequirement
import io.swagger.v3.oas.annotations.tags.Tag
import org.springframework.http.HttpStatus
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController
import java.time.Instant
import java.util.UUID

@RestController
@RequestMapping("/api/v1/notifications")
@Tag(name = "notifications")
class NotificationController(
    private val currentActor: CurrentActor,
    private val inbox: NotificationInbox,
) {
    @GetMapping
    @Operation(summary = "The caller's latest notifications and unread count", security = [SecurityRequirement(name = "basicAuth")])
    fun list(
        @RequestParam(required = false, defaultValue = "false") unreadOnly: Boolean,
    ): NotificationListResponse = NotificationListResponse.from(inbox.list(currentActor.get(), unreadOnly))

    @GetMapping("/unread-count")
    @Operation(summary = "How many notifications the caller has not read", security = [SecurityRequirement(name = "basicAuth")])
    fun unreadCount(): UnreadCountResponse = UnreadCountResponse(inbox.unreadCount(currentActor.get()))

    @PostMapping("/{notificationId}/read")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Mark one of the caller's notifications read", security = [SecurityRequirement(name = "basicAuth")])
    fun markRead(
        @PathVariable notificationId: UUID,
    ) = inbox.markRead(currentActor.get(), notificationId)

    @PostMapping("/read-all")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Mark all of the caller's notifications read", security = [SecurityRequirement(name = "basicAuth")])
    fun markAllRead() = inbox.markAllRead(currentActor.get())
}

data class NotificationResponse(
    val id: UUID,
    val type: String,
    val title: String,
    val alertId: UUID?,
    val incidentId: UUID?,
    val createdAt: Instant,
    val readAt: Instant?,
) {
    companion object {
        fun from(n: Notification) = NotificationResponse(n.id, n.type, n.title, n.alertId, n.incidentId, n.createdAt, n.readAt)
    }
}

data class NotificationListResponse(
    val unreadCount: Int,
    val items: List<NotificationResponse>,
) {
    companion object {
        fun from(view: InboxView) = NotificationListResponse(view.unreadCount, view.items.map(NotificationResponse::from))
    }
}

data class UnreadCountResponse(
    val count: Int,
)
