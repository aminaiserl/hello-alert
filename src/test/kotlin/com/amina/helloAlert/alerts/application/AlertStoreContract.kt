package com.amina.helloAlert.alerts.application

import com.amina.helloAlert.alerts.domain.Alert
import com.amina.helloAlert.alerts.domain.AlertEvent
import com.amina.helloAlert.alerts.domain.AlertEventType
import com.amina.helloAlert.alerts.domain.AlertStatus
import com.amina.helloAlert.alerts.domain.RoutingState
import com.amina.helloAlert.alerts.domain.RoutingStep
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.Instant
import java.util.UUID

/** Shared behavioural contract for every [AlertStore] implementation. */
abstract class AlertStoreContract {
    protected abstract val store: AlertStore

    protected abstract fun givenTeam(): UUID

    protected abstract fun givenUser(): UUID

    protected abstract fun givenService(teamId: UUID): UUID

    private val at = Instant.parse("2026-12-04T10:00:00Z")

    protected fun alert(
        teamId: UUID = givenTeam(),
        reporterId: UUID = givenUser(),
        createdAt: Instant = at,
        severity: Int = 2,
        status: AlertStatus = AlertStatus.CREATED,
    ) = Alert(
        id = UUID.randomUUID(),
        teamId = teamId,
        teamName = "Payments",
        serviceId = givenService(teamId),
        serviceName = "Checkout API",
        title = "Checkout is down",
        description = "502 on every request",
        severity = severity,
        status = status,
        routingState = RoutingState.ROUTED,
        reporterId = reporterId,
        createdAt = createdAt,
        updatedAt = createdAt,
    )

    @Test
    fun `saves and reads an alert`() {
        val alert = alert()

        store.insert(alert)

        assertEquals(alert, store.get(alert.id))
        assertNull(store.get(UUID.randomUUID()))
        assertEquals(listOf(alert), store.findAll(listOf(alert.id, UUID.randomUUID())))
    }

    @Test
    fun `updates an alert only while it still has the expected status`() {
        val alert = alert()
        store.insert(alert)
        val user = givenUser()
        val acknowledged =
            alert.copy(
                status = AlertStatus.ACKNOWLEDGED,
                severity = 1,
                routingState = RoutingState.ESCALATED,
                acknowledgedAt = at.plusSeconds(60),
                acknowledgedBy = user,
                resolvedAt = at.plusSeconds(70),
                resolvedBy = user,
                closedAt = at.plusSeconds(80),
                closedBy = user,
                updatedAt = at.plusSeconds(80),
            )

        assertFalse(store.update(acknowledged, expected = AlertStatus.RESOLVED))
        assertTrue(store.update(acknowledged, expected = AlertStatus.CREATED))

        assertEquals(acknowledged, store.get(alert.id))
        assertFalse(store.update(acknowledged.copy(id = UUID.randomUUID()), expected = AlertStatus.CREATED))
    }

    @Test
    fun `searches visible alerts newest first with filters`() {
        val team = givenTeam()
        val otherTeam = givenTeam()
        val me = givenUser()
        val old = alert(team, createdAt = at, severity = 1)
        val newer = alert(team, createdAt = at.plusSeconds(60), severity = 3, status = AlertStatus.ACKNOWLEDGED)
        val mineElsewhere = alert(otherTeam, reporterId = me, createdAt = at.plusSeconds(30))
        val hidden = alert(otherTeam, createdAt = at.plusSeconds(90))
        listOf(old, newer, mineElsewhere, hidden).forEach(store::insert)
        val visible = AlertFilter(teamIds = setOf(team), orReportedBy = me)

        assertEquals(listOf(newer.id, mineElsewhere.id, old.id), store.search(visible, 10).map { it.id })
        assertEquals(listOf(newer.id), store.search(visible, 1).map { it.id })
        assertEquals(listOf(newer.id, old.id), store.search(visible.copy(teamId = team), 10).map { it.id })
        assertEquals(listOf(newer.id), store.search(visible.copy(status = AlertStatus.ACKNOWLEDGED), 10).map { it.id })
        assertEquals(listOf(old.id), store.search(visible.copy(severity = 1), 10).map { it.id })
        assertEquals(listOf(mineElsewhere.id), store.search(visible.copy(reportedBy = me), 10).map { it.id })
        assertEquals(
            listOf(hidden.id, mineElsewhere.id),
            store.search(AlertFilter(teamIds = null, teamId = otherTeam), 10).map { it.id },
        )
        assertEquals(emptyList<Alert>(), store.search(AlertFilter(teamIds = emptySet()), 10))
    }

    @Test
    fun `records events in order`() {
        val alert = alert()
        store.insert(alert)
        val (alice, bob) = givenUser() to givenUser()
        val created = AlertEvent(UUID.randomUUID(), alert.id, AlertEventType.CREATED, alice, at)
        val notified =
            AlertEvent(
                UUID.randomUUID(),
                alert.id,
                AlertEventType.NOTIFIED,
                null,
                at,
                step = RoutingStep.ALL_MEMBERS,
                recipientIds = listOf(alice, bob),
            )
        val severity =
            AlertEvent(
                UUID.randomUUID(),
                alert.id,
                AlertEventType.SEVERITY_CHANGED,
                bob,
                at.plusSeconds(5),
                fromSeverity = 2,
                toSeverity = 1,
                note = "Wider impact",
            )
        listOf(created, notified, severity).forEach(store::appendEvent)

        assertEquals(listOf(created, notified, severity), store.events(alert.id))
        assertEquals(emptyList<AlertEvent>(), store.events(UUID.randomUUID()))
    }
}
