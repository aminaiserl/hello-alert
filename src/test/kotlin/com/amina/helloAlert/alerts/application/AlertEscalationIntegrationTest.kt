package com.amina.helloAlert.alerts.application

import com.amina.helloAlert.alerts.domain.RoutingState
import com.amina.helloAlert.identity.application.Actor
import com.amina.helloAlert.identity.application.TeamAccess
import com.amina.helloAlert.identity.application.TeamAuthorization
import com.amina.helloAlert.identity.application.TeamRole
import com.amina.helloAlert.identity.application.UserDirectory
import com.amina.helloAlert.notifications.application.NotificationStore
import com.amina.helloAlert.notifications.application.Notifier
import com.amina.helloAlert.oncall.application.OnCallScheduling
import com.amina.helloAlert.oncall.application.RotationDraft
import com.amina.helloAlert.servicecatalog.application.ServiceCatalog
import com.amina.helloAlert.servicecatalog.application.ServiceDirectory
import com.amina.helloAlert.servicecatalog.application.ServiceDraft
import com.amina.helloAlert.support.IntegrationTest
import com.amina.helloAlert.support.TestFixtures
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.temporal.ChronoUnit
import java.util.UUID

/** Escalation through the PostgreSQL adapters, with a use case built on a clock the test moves. */
@IntegrationTest
class AlertEscalationIntegrationTest {
    @Autowired private lateinit var fixtures: TestFixtures

    @Autowired private lateinit var store: AlertStore

    @Autowired private lateinit var queue: EscalationQueue

    @Autowired private lateinit var services: ServiceDirectory

    @Autowired private lateinit var serviceCatalog: ServiceCatalog

    @Autowired private lateinit var oncall: OnCallScheduling

    @Autowired private lateinit var teamAccess: TeamAccess

    @Autowired private lateinit var users: UserDirectory

    @Autowired private lateinit var notifier: Notifier

    @Autowired private lateinit var notifications: NotificationStore

    @Autowired private lateinit var transactions: AlertTransactions

    // Starts at the real time; due steps left by other tests may run too, which these assertions tolerate.
    private var now = Instant.now().truncatedTo(ChronoUnit.SECONDS)
    private val clock =
        object : Clock() {
            override fun getZone() = ZoneOffset.UTC

            override fun withZone(zone: ZoneId?) = this

            override fun instant() = now
        }

    @Test
    fun `escalates through the database queue until someone acknowledges`() {
        val alerting =
            Alerting(store, queue, services, oncall, teamAccess, users, notifier, TeamAuthorization(teamAccess), transactions, clock)
        val owner = fixtures.user()
        val team = fixtures.team(owner = owner)
        val responder = fixtures.user().also { fixtures.member(team, it, TeamRole.RESPONDER) }
        val admin = fixtures.user(admin = true).let { Actor(it.id, it.email, "Admin", true) }
        oncall.updateRotation(admin, team, RotationDraft(listOf(responder.id), LocalDate.now(ZoneOffset.UTC).minusWeeks(1)))
        val service = serviceCatalog.create(admin, team, ServiceDraft("Escalation ${UUID.randomUUID()}", null, null)).service
        val alert = alerting.create(admin, AlertDraft("Queue stuck", "", service.id, 2))

        now = now.plus(Duration.ofMinutes(10))
        alerting.processDueEscalations()
        assertEquals(listOf("ALERT_REMINDER", "ALERT_ASSIGNED"), notifications.list(responder.id, false, 10).map { it.type })
        assertEquals(1, queue.pending(alert.id).size)

        now = now.plus(Duration.ofMinutes(10))
        alerting.processDueEscalations()
        assertEquals(listOf("ALERT_ESCALATED"), notifications.list(owner.id, false, 10).map { it.type })
        assertEquals(RoutingState.ESCALATED, store.get(alert.id)!!.routingState)
        assertEquals(emptyList<EscalationStep>(), queue.pending(alert.id))
    }

    @Test
    fun `acknowledging removes the pending steps from the database`() {
        val alerting =
            Alerting(store, queue, services, oncall, teamAccess, users, notifier, TeamAuthorization(teamAccess), transactions, clock)
        val owner = fixtures.user()
        val team = fixtures.team(owner = owner)
        val admin = fixtures.user(admin = true).let { Actor(it.id, it.email, "Admin", true) }
        oncall.updateRotation(admin, team, RotationDraft(listOf(owner.id), LocalDate.now(ZoneOffset.UTC).minusWeeks(1)))
        val service = serviceCatalog.create(admin, team, ServiceDraft("Ack ${UUID.randomUUID()}", null, null)).service
        val alert = alerting.create(admin, AlertDraft("Disk full", "", service.id, 3))
        assertEquals(1, queue.pending(alert.id).size)

        alerting.acknowledge(Actor(owner.id, owner.email, "Owner", false), alert.id)

        assertEquals(emptyList<EscalationStep>(), queue.pending(alert.id))
    }
}
