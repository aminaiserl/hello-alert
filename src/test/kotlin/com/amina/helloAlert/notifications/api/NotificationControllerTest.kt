package com.amina.helloAlert.notifications.api

import com.amina.helloAlert.notifications.application.NewNotification
import com.amina.helloAlert.notifications.application.Notifier
import com.amina.helloAlert.support.IntegrationTest
import com.amina.helloAlert.support.TestFixtures
import com.amina.helloAlert.support.TestHttp
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.web.server.LocalServerPort
import java.util.UUID

@IntegrationTest
class NotificationControllerTest {
    @LocalServerPort
    private var port: Int = 0

    @Autowired
    private lateinit var fixtures: TestFixtures

    @Autowired
    private lateinit var notifier: Notifier

    private val http by lazy { TestHttp(port) }

    @Test
    fun `a user reads the inbox, marks one and then all notifications read`() {
        val user = fixtures.user()
        val alertId = UUID.randomUUID()
        notifier.notify(listOf(user.id), NewNotification("ALERT_ASSIGNED", "First", alertId))
        notifier.notify(listOf(user.id), NewNotification("ALERT_REMINDER", "Second", alertId))

        val inbox = http.get("/api/v1/notifications", user.credentials)
        assertEquals(200, inbox.statusCode(), inbox.body())
        assertTrue(inbox.body().startsWith("""{"unreadCount":2,"items":[{"id":"""), inbox.body())
        assertTrue(
            inbox.body().contains(""""type":"ALERT_REMINDER","title":"Second","alertId":"$alertId","incidentId":null"""),
            inbox.body(),
        )
        val firstId = Regex(""""id":"([^"]+)"""").findAll(inbox.body()).last().groupValues[1]

        assertEquals(204, http.post("/api/v1/notifications/$firstId/read", null, user.credentials).statusCode())
        assertEquals("""{"count":1}""", http.get("/api/v1/notifications/unread-count", user.credentials).body())
        val unread = http.get("/api/v1/notifications?unreadOnly=true", user.credentials).body()
        assertTrue(unread.contains("Second") && !unread.contains("First"), unread)

        assertEquals(204, http.post("/api/v1/notifications/read-all", null, user.credentials).statusCode())
        assertEquals("""{"count":0}""", http.get("/api/v1/notifications/unread-count", user.credentials).body())
    }

    @Test
    fun `another user's notification is not found and the inbox needs authentication`() {
        val owner = fixtures.user()
        val other = fixtures.user()
        val sent = notifier.notify(listOf(owner.id), NewNotification("ALERT_ASSIGNED", "Private"))

        val response = http.post("/api/v1/notifications/${sent.single().id}/read", null, other.credentials)

        assertEquals(404, response.statusCode())
        assertTrue(response.body().contains("NOTIFICATION_NOT_FOUND"), response.body())
        assertEquals(401, http.get("/api/v1/notifications").statusCode())
    }
}
