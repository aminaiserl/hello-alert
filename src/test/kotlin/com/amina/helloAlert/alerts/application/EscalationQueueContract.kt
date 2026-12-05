package com.amina.helloAlert.alerts.application

import com.amina.helloAlert.alerts.domain.RoutingStep
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.time.Instant
import java.util.UUID

/**
 * Shared behavioural contract for every [EscalationQueue] implementation. Uses dates in 2000 so that steps
 * of other tests sharing the database are never due here.
 */
abstract class EscalationQueueContract {
    protected abstract val queue: EscalationQueue

    /** An existing alert id. */
    protected abstract fun givenAlert(): UUID

    private val at = Instant.parse("2000-01-01T10:00:00Z")

    /** Removes steps left by earlier tests (only those due before 2001, which only these tests create). */
    protected open fun clean() {}

    @BeforeEach
    @AfterEach
    fun cleanUp() = clean()

    private fun step(
        alertId: UUID,
        dueAt: Instant,
        kind: RoutingStep = RoutingStep.RETRY,
    ) = EscalationStep(UUID.randomUUID(), alertId, kind, null, dueAt)

    @Test
    fun `schedules steps and lists an alert's pending steps by due time`() {
        val alert = givenAlert()
        val later = step(alert, at.plusSeconds(600), RoutingStep.OWNER)
        val sooner = step(alert, at)
        queue.schedule(later)
        queue.schedule(sooner)

        assertEquals(listOf(sooner, later), queue.pending(alert))
        assertEquals(emptyList<EscalationStep>(), queue.pending(givenAlert()))
    }

    @Test
    fun `claims due steps earliest first until they are removed`() {
        val (a, b) = givenAlert() to givenAlert()
        val second = step(a, at.plusSeconds(10))
        val first = step(b, at.plusSeconds(5))
        val notDue = step(a, at.plusSeconds(3600))
        listOf(second, first, notDue).forEach(queue::schedule)
        val now = at.plusSeconds(60)

        assertEquals(first, queue.claimNextDue(now))
        queue.remove(first.id)
        assertEquals(second, queue.claimNextDue(now))
        queue.remove(second.id)
        assertNull(queue.claimNextDue(now))

        assertEquals(listOf(notDue), queue.pending(a))
        assertEquals(emptyList<EscalationStep>(), queue.pending(b))
    }

    @Test
    fun `a failed attempt is counted and the step waits until its retry time`() {
        val alert = givenAlert()
        val step = step(alert, at)
        queue.schedule(step)
        val retryAt = at.plusSeconds(120)

        queue.recordFailure(step.id, retryAt)

        val retried = step.copy(dueAt = retryAt, attempts = 1)
        assertEquals(listOf(retried), queue.pending(alert))
        assertNull(queue.claimNextDue(retryAt.minusSeconds(1)))
        assertEquals(retried, queue.claimNextDue(retryAt))
        queue.recordFailure(step.id, retryAt.plusSeconds(60))
        assertEquals(2, queue.pending(alert).single().attempts)
    }

    @Test
    fun `a step given up on is neither due nor pending, and cancelling removes it`() {
        val alert = givenAlert()
        val step = step(alert, at)
        queue.schedule(step)

        queue.recordFailure(step.id, null)

        assertNull(queue.claimNextDue(at.plusSeconds(3600)))
        assertEquals(emptyList<EscalationStep>(), queue.pending(alert))
        assertEquals(1, queue.cancel(alert))
    }

    @Test
    fun `cancels an alert's pending steps`() {
        val (alert, other) = givenAlert() to givenAlert()
        queue.schedule(step(alert, at))
        queue.schedule(step(alert, at.plusSeconds(60)))
        val kept = step(other, at)
        queue.schedule(kept)

        assertEquals(2, queue.cancel(alert))

        assertEquals(emptyList<EscalationStep>(), queue.pending(alert))
        assertEquals(listOf(kept), queue.pending(other))
    }
}
