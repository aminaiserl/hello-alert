package com.amina.helloAlert.postmortem.application

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import java.time.Instant
import java.util.UUID

/**
 * Shared behavioural contract for every [RegenerationQueue]: requests are debounced per incident, at most one run
 * is in flight per incident, and requests made during a run schedule exactly one follow-up run.
 */
abstract class RegenerationQueueContract {
    protected abstract val queue: RegenerationQueue

    protected abstract fun givenIncident(): UUID

    private val t0 = Instant.parse("2026-12-04T10:00:00Z")
    private val lease = t0.plusSeconds(600)

    /** Claims due work, ignoring other tests' incidents (implementations may share a database). */
    private fun claim(
        incident: UUID,
        now: Instant = t0,
        leaseUntil: Instant = lease,
    ): List<RegenerationClaim> = queue.claimDue(now, leaseUntil, 1_000).filter { it.incidentId == incident }

    @Test
    fun `a request becomes due at its due time, and repeated requests coalesce`() {
        val incident = givenIncident()

        queue.request(incident, t0.plusSeconds(5))
        queue.request(incident, t0.plusSeconds(8))

        assertEquals(emptyList<RegenerationClaim>(), claim(incident, now = t0))
        assertEquals(listOf(incident), claim(incident, now = t0.plusSeconds(5)).map { it.incidentId })
    }

    @Test
    fun `at most one run is in flight per incident`() {
        val incident = givenIncident()
        queue.request(incident, t0)
        val first = claim(incident).single()

        queue.request(incident, t0)

        assertEquals(emptyList<RegenerationClaim>(), claim(incident, now = t0.plusSeconds(1)))
        queue.finish(first)
    }

    @Test
    fun `requests during a run schedule exactly one follow-up run`() {
        val incident = givenIncident()
        queue.request(incident, t0)
        val first = claim(incident).single()
        queue.request(incident, t0)
        queue.request(incident, t0)
        queue.request(incident, t0)

        queue.finish(first)

        val followUp = claim(incident, now = t0.plusSeconds(1)).single()
        assertEquals(emptyList<RegenerationClaim>(), claim(incident, now = t0.plusSeconds(2)))
        queue.finish(followUp)
        assertEquals(emptyList<RegenerationClaim>(), claim(incident, now = t0.plusSeconds(3)))
    }

    @Test
    fun `a finished run without new requests leaves nothing to do`() {
        val incident = givenIncident()
        queue.request(incident, t0)

        queue.finish(claim(incident).single())

        assertEquals(emptyList<RegenerationClaim>(), claim(incident, now = t0.plusSeconds(60)))
    }

    @Test
    fun `a run whose lease expired (crashed worker) is claimed again`() {
        val incident = givenIncident()
        queue.request(incident, t0)
        claim(incident, leaseUntil = t0.plusSeconds(30)).single()

        assertEquals(emptyList<RegenerationClaim>(), claim(incident, now = t0.plusSeconds(10)))
        assertEquals(listOf(incident), claim(incident, now = t0.plusSeconds(31)).map { it.incidentId })
    }
}
