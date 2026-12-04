package com.amina.helloAlert.incidents.application

import com.amina.helloAlert.alerts.application.AlertDraft
import com.amina.helloAlert.alerts.application.Alerting
import com.amina.helloAlert.alerts.domain.Alert
import com.amina.helloAlert.alerts.domain.AlertStatus
import com.amina.helloAlert.alerts.infrastructure.DirectAlertTransactions
import com.amina.helloAlert.alerts.infrastructure.InMemoryAlertStore
import com.amina.helloAlert.alerts.infrastructure.InMemoryEscalationQueue
import com.amina.helloAlert.identity.application.Actor
import com.amina.helloAlert.identity.application.NotATeamMember
import com.amina.helloAlert.identity.application.TeamAuthorization
import com.amina.helloAlert.identity.application.TeamRole
import com.amina.helloAlert.identity.infrastructure.InMemoryTeamAccess
import com.amina.helloAlert.identity.infrastructure.InMemoryUsers
import com.amina.helloAlert.incidents.application.events.IncidentStatusChanged
import com.amina.helloAlert.incidents.application.events.IncidentTimelineChanged
import com.amina.helloAlert.incidents.infrastructure.DirectIncidentTransactions
import com.amina.helloAlert.incidents.infrastructure.InMemoryIncidentStore
import com.amina.helloAlert.incidents.infrastructure.InMemoryTimelineStore
import com.amina.helloAlert.notifications.application.NotificationInbox
import com.amina.helloAlert.notifications.infrastructure.InMemoryNotificationStore
import com.amina.helloAlert.oncall.application.OnCallScheduling
import com.amina.helloAlert.oncall.infrastructure.InMemoryOnCallStore
import com.amina.helloAlert.servicecatalog.domain.Service
import com.amina.helloAlert.servicecatalog.infrastructure.InMemoryServices
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.UUID

class IncidentManagementTest {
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
    private val teamNames = mutableMapOf<UUID, String>()
    private val services = InMemoryServices { teamNames[it] }
    private val alerting =
        Alerting(
            InMemoryAlertStore(),
            InMemoryEscalationQueue(),
            services,
            OnCallScheduling(InMemoryOnCallStore(), authorization, teamAccess, users, clock),
            teamAccess,
            users,
            NotificationInbox(InMemoryNotificationStore(), clock),
            authorization,
            DirectAlertTransactions(),
            clock,
        )
    private val store = InMemoryIncidentStore()
    private val published = mutableListOf<Any>()
    private val timeline =
        IncidentTimelineService({ store.get(it)?.teamId }, InMemoryTimelineStore(), published::add, DirectIncidentTransactions())
    private val incidents =
        IncidentManagement(store, timeline, alerting, teamAccess, users, authorization, DirectIncidentTransactions(), published::add, clock)

    private val team = teamAccess.addTeam(name = "Payments").also { teamNames[it] = "Payments" }
    private val otherTeam = teamAccess.addTeam(name = "Search").also { teamNames[it] = "Search" }
    private val owner = member(team, "Olive Owner", TeamRole.OWNER)
    private val alice = member(team, "Alice", TeamRole.RESPONDER)
    private val bob = member(team, "Bob", TeamRole.RESPONDER)
    private val outsider = member(otherTeam, "Oscar", TeamRole.OWNER)
    private val admin = Actor(UUID.randomUUID(), "admin", "Admin", true)
    private val checkout = service(team, "Checkout API")
    private val ledger = service(team, "Ledger")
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
    ): UUID = UUID.randomUUID().also { services.insert(Service(it, name, "", teamId, null, now, now)) }

    private fun alert(
        severity: Int = 2,
        serviceId: UUID = checkout,
        title: String = "Checkout is down",
    ): Alert = alerting.create(alice, AlertDraft(title, "502s", serviceId, severity))

    private fun types(incidentId: UUID) = incidents.timeline(alice, incidentId).map { it.type }

    @Nested
    inner class Creating {
        @Test
        fun `a member opens an incident from alerts of the team`() {
            val first = alert(severity = 3, title = "Checkout slow")
            val second = alert(severity = 2, serviceId = ledger)

            val incident = incidents.create(bob, IncidentDraft(listOf(first.id, second.id), title = null))

            assertEquals(team, incident.teamId)
            assertEquals(1, incident.number)
            assertEquals("Checkout slow", incident.title)
            assertEquals(IncidentStatus.OPEN, incident.status)
            assertEquals(2, incident.severity)
            assertEquals(bob.userId, incident.commanderId)
            assertEquals(now, incident.openedAt)
            assertEquals(listOf("INCIDENT_OPENED", "ALERT_LINKED", "ALERT_LINKED"), types(incident.id))
            assertEquals(
                3,
                published.filterIsInstance<IncidentTimelineChanged>().count { it.incidentId == incident.id && it.teamId == team },
            )
            val view = incidents.get(incident.id)!!
            assertEquals(setOf(checkout, ledger), view.serviceIds)
            assertEquals(listOf(first.id, second.id), view.alerts.map { it.id })
            assertEquals("502s", view.alerts.first().description)
            assertEquals("INC-2", "INC-" + incidents.create(alice, IncidentDraft(listOf(alert().id), "Second")).number)
        }

        @Test
        fun `rejects alerts of other teams, linked or closed alerts, and outsiders`() {
            val mine = alert()
            val theirs = alerting.create(outsider, AlertDraft("Crawler stuck", "", crawler, 2))

            assertEquals(
                "INVALID_INCIDENT",
                assertThrows<InvalidIncident> { incidents.create(alice, IncidentDraft(emptyList(), null)) }.code,
            )
            assertThrows<InvalidIncident> { incidents.create(alice, IncidentDraft(listOf(mine.id, theirs.id), null)) }
            assertThrows<InvalidIncident> { incidents.create(alice, IncidentDraft(listOf(UUID.randomUUID()), null)) }
            assertThrows<InvalidIncident> { incidents.create(alice, IncidentDraft(listOf(mine.id), "x".repeat(201))) }
            assertThrows<NotATeamMember> { incidents.create(outsider, IncidentDraft(listOf(mine.id), null)) }
            incidents.create(alice, IncidentDraft(listOf(mine.id), null))
            assertEquals(
                "ALERT_ALREADY_LINKED",
                assertThrows<AlertAlreadyLinked> { incidents.create(bob, IncidentDraft(listOf(mine.id), null)) }.code,
            )
            val closed = alert()
            alerting.closeForIncident(listOf(closed.id), alice.userId, "closed")
            assertThrows<InvalidIncident> { incidents.create(alice, IncidentDraft(listOf(closed.id), null)) }
        }
    }

    @Nested
    inner class Lifecycle {
        @Test
        fun `moves through investigating and resolved, reopens, and closing closes linked alerts`() {
            val first = alert()
            val second = alert()
            alerting.acknowledge(alice, second.id)
            val incident = incidents.create(alice, IncidentDraft(listOf(first.id, second.id), null))

            incidents.changeStatus(alice, incident.id, IncidentStatus.INVESTIGATING)
            now = now.plusSeconds(60)
            val resolved = incidents.changeStatus(bob, incident.id, IncidentStatus.RESOLVED)
            assertEquals(now, resolved.resolvedAt)
            val reopened = incidents.changeStatus(bob, incident.id, IncidentStatus.INVESTIGATING)
            assertNull(reopened.resolvedAt)
            incidents.changeStatus(bob, incident.id, IncidentStatus.RESOLVED)
            now = now.plusSeconds(60)
            val closed = incidents.changeStatus(owner, incident.id, IncidentStatus.CLOSED)

            assertEquals(IncidentStatus.CLOSED, closed.status)
            assertEquals(now, closed.closedAt)
            assertEquals(listOf(AlertStatus.CLOSED, AlertStatus.CLOSED), alerting.findAll(listOf(first.id, second.id)).map { it.status })
            assertEquals(
                listOf(
                    "STATUS_CHANGED",
                    "STATUS_CHANGED",
                    "STATUS_CHANGED",
                    "STATUS_CHANGED",
                    "STATUS_CHANGED",
                    "ALERT_CLOSED",
                    "ALERT_CLOSED",
                ),
                types(incident.id).drop(3),
            )
            val transitions = published.filterIsInstance<IncidentStatusChanged>().map { it.from to it.to }
            assertEquals(
                listOf(
                    IncidentStatus.OPEN to IncidentStatus.INVESTIGATING,
                    IncidentStatus.INVESTIGATING to IncidentStatus.RESOLVED,
                    IncidentStatus.RESOLVED to IncidentStatus.INVESTIGATING,
                    IncidentStatus.INVESTIGATING to IncidentStatus.RESOLVED,
                    IncidentStatus.RESOLVED to IncidentStatus.CLOSED,
                ),
                transitions,
            )
            val change = incidents.timeline(alice, incident.id)[3]
            assertEquals(mapOf("from" to "OPEN", "to" to "INVESTIGATING"), change.details)
            assertEquals(alice.userId, change.actorId)
        }

        @Test
        fun `illegal transitions are rejected and closed incidents cannot change alerts`() {
            val incident = incidents.create(alice, IncidentDraft(listOf(alert().id), null))

            val error = assertThrows<IllegalIncidentTransition> { incidents.changeStatus(alice, incident.id, IncidentStatus.RESOLVED) }
            assertEquals("ILLEGAL_INCIDENT_TRANSITION", error.code)
            assertThrows<IllegalIncidentTransition> { incidents.changeStatus(alice, incident.id, IncidentStatus.OPEN) }
            incidents.changeStatus(alice, incident.id, IncidentStatus.INVESTIGATING)
            incidents.changeStatus(alice, incident.id, IncidentStatus.RESOLVED)
            incidents.changeStatus(alice, incident.id, IncidentStatus.CLOSED)
            assertThrows<IllegalIncidentTransition> { incidents.changeStatus(alice, incident.id, IncidentStatus.INVESTIGATING) }
            assertEquals("INCIDENT_CLOSED", assertThrows<IncidentClosed> { incidents.linkAlert(alice, incident.id, alert().id) }.code)
            assertThrows<NotATeamMember> { incidents.details(outsider, incident.id) }
            assertEquals("INCIDENT_NOT_FOUND", assertThrows<IncidentNotFound> { incidents.details(alice, UUID.randomUUID()) }.code)
        }
    }

    @Nested
    inner class Alerts {
        @Test
        fun `linking and unlinking alerts follows the most severe alert unless overridden`() {
            val moderate = alert(severity = 3)
            val incident = incidents.create(alice, IncidentDraft(listOf(moderate.id), null))
            val critical = alert(severity = 1)

            assertEquals(1, incidents.linkAlert(bob, incident.id, critical.id).severity)
            assertEquals(3, incidents.unlinkAlert(bob, incident.id, critical.id).severity)
            assertEquals(
                listOf("ALERT_LINKED", "SEVERITY_CHANGED", "ALERT_UNLINKED", "SEVERITY_CHANGED"),
                types(incident.id).drop(2),
            )
            assertEquals("LAST_LINKED_ALERT", assertThrows<LastLinkedAlert> { incidents.unlinkAlert(bob, incident.id, moderate.id) }.code)
            assertEquals("ALERT_NOT_LINKED", assertThrows<AlertNotLinked> { incidents.unlinkAlert(bob, incident.id, critical.id) }.code)

            val changed = incidents.changeSeverity(owner, incident.id, 2, " Partner impact ")
            assertEquals(2, changed.severity)
            assertTrue(changed.severityOverridden)
            assertEquals(mapOf("from" to 3, "to" to 2, "reason" to "Partner impact"), incidents.timeline(alice, incident.id).last().details)
            assertEquals(2, incidents.linkAlert(bob, incident.id, critical.id).severity)
            assertThrows<InvalidSeverityChange> { incidents.changeSeverity(owner, incident.id, 1, " ") }
        }

        @Test
        fun `alerts of another team or linked elsewhere cannot be linked`() {
            val incident = incidents.create(alice, IncidentDraft(listOf(alert().id), null))
            val other = incidents.create(alice, IncidentDraft(listOf(alert().id), null))
            val theirs = alerting.create(outsider, AlertDraft("Crawler stuck", "", crawler, 2))

            assertThrows<InvalidIncident> { incidents.linkAlert(alice, incident.id, theirs.id) }
            assertThrows<AlertAlreadyLinked> {
                incidents.linkAlert(
                    alice,
                    incident.id,
                    incidents
                        .get(other.id)!!
                        .alerts
                        .single()
                        .id,
                )
            }
            assertEquals(
                listOf(
                    incident.id,
                ),
                incidents
                    .list(
                        alice,
                        IncidentQuery(
                            alertId =
                                incidents
                                    .get(incident.id)!!
                                    .alerts
                                    .single()
                                    .id,
                        ),
                    ).map {
                        it.id
                    },
            )
        }
    }

    @Nested
    inner class Collaboration {
        @Test
        fun `notes go on the timeline and the commander can be reassigned to a member`() {
            val incident = incidents.create(alice, IncidentDraft(listOf(alert().id), null))
            now = now.plusSeconds(30)

            val note = incidents.addNote(bob, incident.id, "  Rolled back to v41.\nErrors dropping. ")

            assertEquals("NOTE", note.type)
            assertEquals("Rolled back to v41.", note.summary)
            assertEquals(mapOf("text" to "Rolled back to v41.\nErrors dropping."), note.details)
            assertEquals(bob.userId, note.actorId)
            assertEquals(now, note.occurredAt)
            assertThrows<InvalidNote> { incidents.addNote(bob, incident.id, " ") }

            assertEquals(owner.userId, incidents.assignCommander(alice, incident.id, owner.userId).commanderId)
            assertEquals("COMMANDER_CHANGED", types(incident.id).last())
            assertThrows<InvalidCommander> { incidents.assignCommander(alice, incident.id, outsider.userId) }
        }

        @Test
        fun `lists incidents of the caller's teams with filters`() {
            val first = incidents.create(alice, IncidentDraft(listOf(alert().id), null))
            now = now.plusSeconds(1)
            val second = incidents.create(alice, IncidentDraft(listOf(alert().id), null))
            incidents.changeStatus(alice, second.id, IncidentStatus.INVESTIGATING)
            val theirs =
                incidents.create(
                    outsider,
                    IncidentDraft(listOf(alerting.create(outsider, AlertDraft("x", "", crawler, 2)).id), null),
                )

            assertEquals(listOf(second.id, first.id), incidents.list(bob, IncidentQuery()).map { it.id })
            assertEquals(listOf(second.id), incidents.list(bob, IncidentQuery(status = IncidentStatus.INVESTIGATING)).map { it.id })
            assertEquals(listOf(theirs.id, second.id, first.id), incidents.list(admin, IncidentQuery()).map { it.id })
            assertEquals(listOf(theirs.id), incidents.list(admin, IncidentQuery(teamId = otherTeam)).map { it.id })
        }

        @Test
        fun `details name the people involved`() {
            val incident = incidents.create(alice, IncidentDraft(listOf(alert().id), null))

            val details = incidents.details(bob, incident.id)

            assertEquals("Alice", details.people[alice.userId])
            assertEquals(1, details.alerts.size)
        }
    }
}
