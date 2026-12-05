package com.amina.helloAlert.alerts.application

import com.amina.helloAlert.alerts.domain.AlertEventType
import com.amina.helloAlert.alerts.domain.AlertStatus
import com.amina.helloAlert.alerts.domain.RoutingState
import com.amina.helloAlert.alerts.domain.RoutingStep
import com.amina.helloAlert.alerts.infrastructure.DirectAlertTransactions
import com.amina.helloAlert.alerts.infrastructure.InMemoryAlertStore
import com.amina.helloAlert.alerts.infrastructure.InMemoryEscalationQueue
import com.amina.helloAlert.identity.application.Actor
import com.amina.helloAlert.identity.application.NotATeamMember
import com.amina.helloAlert.identity.application.TeamAuthorization
import com.amina.helloAlert.identity.application.TeamRole
import com.amina.helloAlert.identity.infrastructure.InMemoryTeamAccess
import com.amina.helloAlert.identity.infrastructure.InMemoryUsers
import com.amina.helloAlert.notifications.application.NewNotification
import com.amina.helloAlert.notifications.application.Notification
import com.amina.helloAlert.notifications.application.NotificationInbox
import com.amina.helloAlert.notifications.application.Notifier
import com.amina.helloAlert.notifications.infrastructure.InMemoryNotificationStore
import com.amina.helloAlert.oncall.application.OnCallScheduling
import com.amina.helloAlert.oncall.application.RotationDraft
import com.amina.helloAlert.oncall.application.SettingsDraft
import com.amina.helloAlert.oncall.infrastructure.InMemoryOnCallStore
import com.amina.helloAlert.servicecatalog.domain.Service
import com.amina.helloAlert.servicecatalog.infrastructure.InMemoryServices
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.time.Clock
import java.time.DayOfWeek
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.UUID

class AlertingTest {
    // Friday 4 December 2026; the default handoff is Monday 09:00 UTC.
    private var now = Instant.parse("2026-12-04T10:00:00Z")
    private val clock =
        object : Clock() {
            override fun getZone() = ZoneOffset.UTC

            override fun withZone(zone: ZoneId?) = this

            override fun instant() = now
        }
    private val teamAccess = InMemoryTeamAccess()
    private val users = InMemoryUsers(teamAccess)
    private val authorization = TeamAuthorization(teamAccess)
    private val oncall = OnCallScheduling(InMemoryOnCallStore(), authorization, teamAccess, users, clock)
    private val teamNames = mutableMapOf<UUID, String>()
    private val services = InMemoryServices { teamNames[it] }
    private val notifications = InMemoryNotificationStore()
    private val store = InMemoryAlertStore()
    private val queue = InMemoryEscalationQueue()

    /** Notifying about these alerts throws, to simulate an escalation step that fails. */
    private val brokenAlerts = mutableSetOf<UUID>()
    private val inbox = NotificationInbox(notifications, clock)
    private val notifier =
        object : Notifier {
            override fun notify(
                userIds: Collection<UUID>,
                notification: NewNotification,
            ): List<Notification> {
                check(notification.alertId !in brokenAlerts) { "notification store unavailable" }
                return inbox.notify(userIds, notification)
            }
        }
    private val alerting =
        Alerting(
            store,
            queue,
            services,
            oncall,
            teamAccess,
            users,
            notifier,
            authorization,
            DirectAlertTransactions(),
            clock,
        )

    private val team = teamAccess.addTeam(name = "Payments").also { teamNames[it] = "Payments" }
    private val otherTeam = teamAccess.addTeam(name = "Search").also { teamNames[it] = "Search" }
    private val owner = member(team, "Olive Owner", TeamRole.OWNER)
    private val alice = member(team, "Alice", TeamRole.RESPONDER)
    private val bob = member(team, "Bob", TeamRole.RESPONDER)
    private val outsider = member(otherTeam, "Oscar Outsider", TeamRole.OWNER)
    private val admin = Actor(UUID.randomUUID(), "admin", "Admin", true)
    private val checkout = service(team, "Checkout API")
    private val crawler = service(otherTeam, "Crawler")

    private fun member(
        teamId: UUID,
        name: String,
        role: TeamRole,
    ): Actor {
        val id = users.add("${UUID.randomUUID()}@example.com", name)
        teamAccess.addMember(teamId, role, userId = id, fullName = name)
        return Actor(id, "$id@example.com", name, false)
    }

    private fun service(
        teamId: UUID,
        name: String,
    ): UUID {
        val id = UUID.randomUUID()
        services.insert(Service(id, name, "", teamId, null, now, now))
        return id
    }

    private fun onCall(vararg actors: Actor) =
        oncall.updateRotation(admin, team, RotationDraft(actors.map { it.userId }, LocalDate.parse("2026-11-30")))

    private fun report(
        by: Actor = outsider,
        serviceId: UUID = checkout,
        severity: Int = 2,
        title: String = "Checkout is down",
    ) = alerting.create(by, AlertDraft(title, "502 on every request", serviceId, severity))

    private fun inboxOf(actor: Actor) = notifications.all().filter { it.userId == actor.userId }

    private fun advance(minutes: Long) {
        now = now.plus(Duration.ofMinutes(minutes))
    }

    @Nested
    inner class Reporting {
        @Test
        fun `anyone reports an alert, which is routed to the team of the service and its on-call responder`() {
            onCall(alice)

            val alert = report(by = outsider, severity = 1)

            assertEquals(team, alert.teamId)
            assertEquals("Payments", alert.teamName)
            assertEquals(checkout, alert.serviceId)
            assertEquals("Checkout API", alert.serviceName)
            assertEquals(outsider.userId, alert.reporterId)
            assertEquals(AlertStatus.CREATED, alert.status)
            assertEquals(RoutingState.ROUTED, alert.routingState)
            assertEquals(now, alert.createdAt)
            val notification = inboxOf(alice).single()
            assertEquals("ALERT_ASSIGNED", notification.type)
            assertEquals(alert.id, notification.alertId)
            assertEquals("SEV1 Checkout API: Checkout is down", notification.title)
            assertEquals(emptyList<Any>(), inboxOf(bob) + inboxOf(owner))
            val details = alerting.get(outsider, alert.id)
            assertEquals(listOf(AlertEventType.CREATED, AlertEventType.NOTIFIED), details.events.map { it.type })
            assertEquals(RoutingStep.RESPONDER, details.events[1].step)
            assertEquals(listOf(alice.userId), details.events[1].recipientIds)
            assertEquals(now.plus(Duration.ofMinutes(10)), details.nextEscalationAt)
            assertEquals("Alice", details.people[alice.userId])
            assertEquals("Oscar Outsider", details.people[outsider.userId])
        }

        @Test
        fun `without a responder every member including the owner is notified and the alert needs attention`() {
            val alert = report()

            assertEquals(RoutingState.NEEDS_ATTENTION, alert.routingState)
            listOf(owner, alice, bob).forEach { assertEquals(listOf("ALERT_UNROUTED"), inboxOf(it).map { n -> n.type }) }
            val notified = alerting.get(alice, alert.id).events.last()
            assertEquals(RoutingStep.ALL_MEMBERS, notified.step)
            assertEquals(setOf(owner.userId, alice.userId, bob.userId), notified.recipientIds.toSet())
            assertNull(alerting.get(alice, alert.id).nextEscalationAt)
        }

        @Test
        fun `trims input and rejects invalid alerts`() {
            assertEquals("Checkout is down", report(title = "  Checkout is down ").title)

            listOf(
                AlertDraft(" ", "d", checkout, 2),
                AlertDraft("x".repeat(201), "d", checkout, 2),
                AlertDraft("t", "d", checkout, 0),
                AlertDraft("t", "d", checkout, 4),
                AlertDraft("t", "x".repeat(10_001), checkout, 2),
            ).forEach { draft ->
                val error = assertThrows<InvalidAlert> { alerting.create(alice, draft) }
                assertEquals("INVALID_ALERT", error.code)
            }
            services.archive(crawler, now)
            assertThrows<InvalidAlert> { alerting.create(alice, AlertDraft("t", "d", crawler, 2)) }
            assertThrows<InvalidAlert> { alerting.create(alice, AlertDraft("t", "d", UUID.randomUUID(), 2)) }
        }
    }

    @Nested
    inner class Escalation {
        @Test
        fun `retries the responder after the timeout, then notifies the owner`() {
            onCall(alice)
            val alert = report()

            advance(9)
            assertEquals(0, alerting.processDueEscalations())
            advance(1)
            assertEquals(1, alerting.processDueEscalations())

            assertEquals(listOf("ALERT_ASSIGNED", "ALERT_REMINDER"), inboxOf(alice).map { it.type })
            assertEquals(emptyList<Any>(), inboxOf(owner))
            assertEquals(now.plus(Duration.ofMinutes(10)), alerting.get(alice, alert.id).nextEscalationAt)

            advance(10)
            assertEquals(1, alerting.processDueEscalations())

            assertEquals(listOf("ALERT_ESCALATED"), inboxOf(owner).map { it.type })
            assertEquals(2, inboxOf(alice).size)
            val details = alerting.get(alice, alert.id)
            assertEquals(RoutingState.ESCALATED, details.alert.routingState)
            assertEquals(listOf(RoutingStep.RESPONDER, RoutingStep.RETRY, RoutingStep.OWNER), details.events.mapNotNull { it.step })
            assertNull(details.nextEscalationAt)

            advance(60)
            assertEquals(0, alerting.processDueEscalations())
        }

        @Test
        fun `uses the team's acknowledgement timeout`() {
            oncall.updateSettings(admin, team, SettingsDraft("UTC", DayOfWeek.MONDAY, "09:00", 3))
            onCall(alice)
            report()

            advance(3)
            alerting.processDueEscalations()

            assertEquals(2, inboxOf(alice).size)
        }

        @Test
        fun `a failing step does not block the other due steps and is retried with backoff`() {
            onCall(alice)
            val broken = report(title = "Broken")
            val healthy = report(title = "Healthy")
            brokenAlerts += broken.id

            advance(10)
            assertEquals(1, alerting.processDueEscalations())

            assertEquals(listOf(healthy.id), inboxOf(alice).filter { it.type == "ALERT_REMINDER" }.map { it.alertId })
            assertEquals(1, queue.pending(broken.id).single().attempts)
            assertEquals(now.plus(Duration.ofMinutes(1)), alerting.get(alice, broken.id).nextEscalationAt)
            assertEquals(0, alerting.processDueEscalations())

            brokenAlerts.clear()
            advance(1)
            assertEquals(1, alerting.processDueEscalations())

            assertEquals(2, inboxOf(alice).count { it.type == "ALERT_REMINDER" })
            assertEquals(RoutingStep.OWNER, queue.pending(broken.id).single().kind)
        }

        @Test
        fun `a step that keeps failing backs off exponentially and is given up after five attempts`() {
            onCall(alice)
            val broken = report()
            brokenAlerts += broken.id
            advance(10)

            val retryDelays =
                (1..5).map {
                    val before = now
                    assertEquals(0, alerting.processDueEscalations())
                    val next = alerting.get(alice, broken.id).nextEscalationAt ?: return@map null
                    now = next
                    Duration.between(before, next).toMinutes()
                }

            assertEquals(listOf(1L, 2L, 4L, 8L, null), retryDelays)
            assertEquals(emptyList<EscalationStep>(), queue.pending(broken.id))
            advance(60 * 24)
            assertEquals(0, alerting.processDueEscalations())
            assertEquals(listOf("ALERT_ASSIGNED"), inboxOf(alice).map { it.type })
        }

        @Test
        fun `acknowledging cancels pending escalation steps`() {
            onCall(bob)
            val alert = report()
            advance(5)

            alerting.acknowledge(bob, alert.id)
            advance(60)

            assertEquals(0, alerting.processDueEscalations())
            assertEquals(1, inboxOf(bob).size)
            assertEquals(emptyList<Any>(), inboxOf(owner))
            assertNull(alerting.get(bob, alert.id).nextEscalationAt)
        }
    }

    @Nested
    inner class Lifecycle {
        @Test
        fun `members acknowledge, resolve and close an alert, and each transition is recorded`() {
            val alert = report()

            advance(1)
            val acknowledged = alerting.acknowledge(alice, alert.id)
            assertEquals(AlertStatus.ACKNOWLEDGED, acknowledged.status)
            assertEquals(alice.userId, acknowledged.acknowledgedBy)
            assertEquals(now, acknowledged.acknowledgedAt)
            advance(1)
            val resolved = alerting.resolve(bob, alert.id)
            assertEquals(AlertStatus.RESOLVED, resolved.status)
            assertEquals(bob.userId, resolved.resolvedBy)
            advance(1)
            val closed = alerting.close(admin, alert.id)
            assertEquals(AlertStatus.CLOSED, closed.status)
            assertEquals(admin.userId, closed.closedBy)
            assertEquals(now, closed.updatedAt)

            val events = alerting.get(alice, alert.id).events
            assertEquals(
                listOf(AlertEventType.ACKNOWLEDGED, AlertEventType.RESOLVED, AlertEventType.CLOSED),
                events.drop(2).map { it.type },
            )
            assertEquals(listOf(alice.userId, bob.userId, admin.userId), events.drop(2).map { it.actorId })
        }

        @Test
        fun `illegal transitions are rejected`() {
            val alert = report()

            assertEquals("ILLEGAL_ALERT_TRANSITION", assertThrows<IllegalAlertTransition> { alerting.resolve(alice, alert.id) }.code)
            assertThrows<IllegalAlertTransition> { alerting.close(alice, alert.id) }
            alerting.acknowledge(alice, alert.id)
            assertThrows<IllegalAlertTransition> { alerting.acknowledge(bob, alert.id) }
        }

        @Test
        fun `only team members and the administrator handle alerts`() {
            val alert = report(by = alice)

            assertThrows<NotATeamMember> { alerting.acknowledge(outsider, alert.id) }
            assertThrows<NotATeamMember> { alerting.changeSeverity(outsider, alert.id, 1, "worse") }
            assertEquals(AlertStatus.ACKNOWLEDGED, alerting.acknowledge(admin, alert.id).status)
            assertEquals("ALERT_NOT_FOUND", assertThrows<AlertNotFound> { alerting.acknowledge(alice, UUID.randomUUID()) }.code)
        }

        @Test
        fun `changing the severity needs a reason and is audited`() {
            val alert = report(severity = 3)
            advance(2)

            val changed = alerting.changeSeverity(bob, alert.id, 1, "  Card payments fail too ")

            assertEquals(1, changed.severity)
            val event = alerting.get(bob, alert.id).events.last()
            assertEquals(AlertEventType.SEVERITY_CHANGED, event.type)
            assertEquals(3, event.fromSeverity)
            assertEquals(1, event.toSeverity)
            assertEquals("Card payments fail too", event.note)
            assertEquals(bob.userId, event.actorId)
            assertEquals(now, event.occurredAt)
            assertThrows<InvalidSeverityChange> { alerting.changeSeverity(bob, alert.id, 2, " ") }
            assertThrows<InvalidSeverityChange> { alerting.changeSeverity(bob, alert.id, 1, "same") }
            assertThrows<InvalidSeverityChange> { alerting.changeSeverity(bob, alert.id, 5, "bad") }
        }

        @Test
        fun `closed alerts keep their severity`() {
            val alert = report()
            alerting.closeForIncident(listOf(alert.id), alice.userId, "Closed with incident INC-1")

            assertEquals("ALERT_CLOSED", assertThrows<AlertClosed> { alerting.changeSeverity(alice, alert.id, 1, "late") }.code)
        }
    }

    @Nested
    inner class Reading {
        @Test
        fun `members see their teams' alerts and reporters see what they reported`() {
            val paymentsAlert = report(by = alice)
            val reported = report(by = alice, serviceId = crawler)
            val searchAlert = report(by = outsider, serviceId = crawler)

            assertEquals(listOf(paymentsAlert.id), alerting.list(bob, AlertQuery()).map { it.id })
            assertEquals(setOf(paymentsAlert.id, reported.id), alerting.list(alice, AlertQuery()).map { it.id }.toSet())
            assertEquals(3, alerting.list(admin, AlertQuery()).size)
            assertEquals(searchAlert.id, alerting.get(outsider, searchAlert.id).alert.id)
            assertEquals(reported.id, alerting.get(alice, reported.id).alert.id)
            assertThrows<NotATeamMember> { alerting.get(bob, searchAlert.id) }
            assertThrows<AlertNotFound> { alerting.get(bob, UUID.randomUUID()) }
        }

        @Test
        fun `filters by team, status, severity and mine`() {
            advance(1)
            val critical = report(by = alice, severity = 1)
            advance(1)
            val moderate = report(by = bob, severity = 3)
            alerting.acknowledge(alice, moderate.id)
            advance(1)
            val search = report(by = alice, serviceId = crawler)

            assertEquals(listOf(search.id, moderate.id, critical.id), alerting.list(admin, AlertQuery()).map { it.id })
            assertEquals(listOf(moderate.id, critical.id), alerting.list(admin, AlertQuery(teamId = team)).map { it.id })
            assertEquals(listOf(moderate.id), alerting.list(alice, AlertQuery(status = AlertStatus.ACKNOWLEDGED)).map { it.id })
            assertEquals(listOf(critical.id), alerting.list(alice, AlertQuery(severity = 1)).map { it.id })
            assertEquals(listOf(search.id, critical.id), alerting.list(alice, AlertQuery(mine = true)).map { it.id })
        }
    }

    @Nested
    inner class ForIncidents {
        @Test
        fun `closes linked alerts that are still open, records it and cancels escalation`() {
            onCall(alice)
            val open = report()
            val acknowledged = report()
            alerting.acknowledge(alice, acknowledged.id)
            val closedAlready = report()
            alerting.acknowledge(alice, closedAlready.id)
            alerting.resolve(alice, closedAlready.id)
            alerting.close(alice, closedAlready.id)
            advance(1)

            val closed = alerting.closeForIncident(listOf(open.id, acknowledged.id, closedAlready.id), bob.userId, "Closed with INC-7")

            assertEquals(setOf(open.id, acknowledged.id), closed.map { it.id }.toSet())
            closed.forEach {
                assertEquals(AlertStatus.CLOSED, it.status)
                assertEquals(bob.userId, it.closedBy)
                assertEquals(now, it.closedAt)
            }
            val event = alerting.get(alice, open.id).events.last()
            assertEquals(AlertEventType.CLOSED, event.type)
            assertEquals("Closed with INC-7", event.note)
            assertNull(alerting.get(alice, open.id).nextEscalationAt)
            assertNotNull(alerting.find(open.id))
            assertEquals(3, alerting.findAll(listOf(open.id, acknowledged.id, closedAlready.id, UUID.randomUUID())).size)
        }
    }
}
