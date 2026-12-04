package com.amina.helloAlert.alerts.application

import com.amina.helloAlert.alerts.domain.RoutingStep
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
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
    fun `hands due steps to the handler in due order, at most limit, and removes them`() {
        val (a, b) = givenAlert() to givenAlert()
        val second = step(a, at.plusSeconds(10))
        val first = step(b, at.plusSeconds(5))
        val third = step(b, at.plusSeconds(20))
        val notDue = step(a, at.plusSeconds(3600))
        listOf(second, first, third, notDue).forEach(queue::schedule)
        val handled = mutableListOf<EscalationStep>()

        assertEquals(2, queue.processDue(at.plusSeconds(60), 2) { handled += it })
        assertEquals(1, queue.processDue(at.plusSeconds(60), 10) { handled += it })
        assertEquals(0, queue.processDue(at.plusSeconds(60), 10) { handled += it })

        assertEquals(listOf(first, second, third), handled)
        assertEquals(listOf(notDue), queue.pending(a))
        assertEquals(emptyList<EscalationStep>(), queue.pending(b))
    }

    @Test
    fun `steps scheduled by the handler wait for the next round`() {
        val alert = givenAlert()
        queue.schedule(step(alert, at))
        val next = step(alert, at, RoutingStep.OWNER)

        assertEquals(1, queue.processDue(at, 10) { queue.schedule(next) })

        assertEquals(listOf(next), queue.pending(alert))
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
