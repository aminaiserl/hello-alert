package com.amina.helloAlert.alerts.infrastructure

import com.amina.helloAlert.alerts.application.AlertStoreContract
import com.amina.helloAlert.alerts.application.AlertTransactions
import com.amina.helloAlert.alerts.application.EscalationQueueContract
import com.amina.helloAlert.alerts.application.EscalationStep
import com.amina.helloAlert.alerts.domain.Alert
import com.amina.helloAlert.alerts.domain.AlertStatus
import com.amina.helloAlert.alerts.domain.RoutingState
import com.amina.helloAlert.alerts.domain.RoutingStep
import com.amina.helloAlert.support.IntegrationTest
import com.amina.helloAlert.support.TestFixtures
import org.jooq.DSLContext
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import java.sql.Timestamp
import java.time.Instant
import java.util.UUID
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Seeds a service row for alert foreign keys (the servicecatalog table is read-only to alerts in production code). */
private fun DSLContext.seedService(teamId: UUID): UUID {
    val id = UUID.randomUUID()
    execute(
        "INSERT INTO services (id, name, description, team_id, created_at, updated_at) VALUES (?, ?, '', ?, ?, ?)",
        id,
        "Service $id",
        teamId,
        Timestamp.from(Instant.now()),
        Timestamp.from(Instant.now()),
    )
    return id
}

@IntegrationTest
class JooqAlertStoreTest : AlertStoreContract() {
    @Autowired
    private lateinit var fixtures: TestFixtures

    @Autowired
    private lateinit var dsl: DSLContext

    @Autowired
    private lateinit var jooqStore: JooqAlertStore

    override val store get() = jooqStore

    override fun givenTeam(): UUID = fixtures.team()

    override fun givenUser(): UUID = fixtures.user().id

    override fun givenService(teamId: UUID): UUID = dsl.seedService(teamId)
}

@IntegrationTest
class JooqEscalationQueueTest : EscalationQueueContract() {
    @Autowired
    private lateinit var fixtures: TestFixtures

    @Autowired
    private lateinit var dsl: DSLContext

    @Autowired
    private lateinit var alerts: JooqAlertStore

    @Autowired
    private lateinit var jooqQueue: JooqEscalationQueue

    @Autowired
    private lateinit var transactions: AlertTransactions

    override val queue get() = jooqQueue

    override fun clean() {
        dsl.execute("DELETE FROM alert_escalation_steps WHERE due_at < '2001-01-01'")
    }

    override fun givenAlert(): UUID {
        val team = fixtures.team()
        val now = Instant.now()
        val alert =
            Alert(
                UUID.randomUUID(),
                team,
                "Team",
                dsl.seedService(team),
                "Service",
                "Title",
                "",
                2,
                AlertStatus.CREATED,
                RoutingState.ROUTED,
                fixtures.user().id,
                now,
                now,
            )
        alerts.insert(alert)
        return alert.id
    }

    @Test
    fun `a step held by one poller is skipped by another`() {
        val alert = givenAlert()
        val at = Instant.parse("2000-01-02T10:00:00Z")
        val step = EscalationStep(UUID.randomUUID(), alert, RoutingStep.RETRY, null, at)
        jooqQueue.schedule(step)
        val claimed = CountDownLatch(1)
        val release = CountDownLatch(1)

        val first =
            CompletableFuture.supplyAsync {
                transactions.run {
                    val held = jooqQueue.claimNextDue(at)
                    claimed.countDown()
                    release.await(10, TimeUnit.SECONDS)
                    held?.also { jooqQueue.remove(it.id) }
                }
            }
        claimed.await(10, TimeUnit.SECONDS)
        val claimedMeanwhile = transactions.run { jooqQueue.claimNextDue(at) }
        release.countDown()

        assertEquals(step, first.get(10, TimeUnit.SECONDS))
        assertNull(claimedMeanwhile)
        assertEquals(emptyList<EscalationStep>(), jooqQueue.pending(alert))
    }
}
