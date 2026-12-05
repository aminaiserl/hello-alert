package com.amina.helloAlert.postmortem.application

import com.amina.helloAlert.postmortem.domain.Postmortem
import com.amina.helloAlert.postmortem.domain.PostmortemStatus
import java.time.Instant
import java.util.UUID

/** Which postmortems to return: of [teamIds] (null = every team), narrowed by the other fields. */
data class PostmortemFilter(
    val teamIds: Set<UUID>?,
    val teamId: UUID? = null,
    val status: PostmortemStatus? = null,
)

/** Persistence port for postmortems (one per incident). */
interface PostmortemStore {
    /** Inserts [postmortem] unless its incident already has one; returns whether it was inserted. */
    fun insertIfAbsent(postmortem: Postmortem): Boolean

    fun get(postmortemId: UUID): Postmortem?

    fun forIncident(incidentId: UUID): Postmortem?

    /** Replaces the postmortem if its stored revision is still [expectedRevision]; [postmortem] carries the new revision. */
    fun update(
        postmortem: Postmortem,
        expectedRevision: Long,
    ): Boolean

    /** Matching postmortems, most recently updated first. */
    fun search(
        filter: PostmortemFilter,
        limit: Int,
    ): List<Postmortem>
}

/** A claimed regeneration run; pass it back to [RegenerationQueue.finish]. */
data class RegenerationClaim(
    val incidentId: UUID,
    /** The request counter seen at claim time: requests after it schedule a follow-up run. */
    val ticket: Long,
)

/**
 * Debounced, per-incident regeneration requests (a DB-backed "dirty" flag). At most one run per incident is in
 * flight; any number of requests made while it runs schedule exactly one follow-up run.
 */
interface RegenerationQueue {
    /** Marks the incident dirty. A request already pending keeps its (earlier) due time, so bursts coalesce. */
    fun request(
        incidentId: UUID,
        dueAt: Instant,
    )

    /**
     * Claims up to [limit] dirty incidents due at [now] with no run in flight (or whose run's lease expired),
     * leasing them until [leaseUntil]. Safe with several instances (`FOR UPDATE SKIP LOCKED`).
     */
    fun claimDue(
        now: Instant,
        leaseUntil: Instant,
        limit: Int,
    ): List<RegenerationClaim>

    /** Ends the run: clears the request it covered and releases the lease; later requests stay pending. */
    fun finish(claim: RegenerationClaim)
}

/** Runs a block atomically (one database transaction in production, joining an outer one). */
interface PostmortemTransactions {
    fun <T> run(block: () -> T): T
}
