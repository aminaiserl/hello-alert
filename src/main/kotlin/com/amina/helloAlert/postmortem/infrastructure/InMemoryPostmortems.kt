package com.amina.helloAlert.postmortem.infrastructure

import com.amina.helloAlert.postmortem.application.PostmortemFilter
import com.amina.helloAlert.postmortem.application.PostmortemStore
import com.amina.helloAlert.postmortem.application.PostmortemTransactions
import com.amina.helloAlert.postmortem.application.RegenerationClaim
import com.amina.helloAlert.postmortem.application.RegenerationQueue
import com.amina.helloAlert.postmortem.domain.Postmortem
import java.time.Instant
import java.util.UUID

/** In-memory [PostmortemStore] for unit tests. */
class InMemoryPostmortemStore : PostmortemStore {
    private val postmortems = linkedMapOf<UUID, Postmortem>()

    override fun insertIfAbsent(postmortem: Postmortem): Boolean =
        synchronized(this) {
            if (postmortems.values.any { it.incidentId == postmortem.incidentId }) return false
            postmortems[postmortem.id] = postmortem
            true
        }

    override fun get(postmortemId: UUID): Postmortem? = synchronized(this) { postmortems[postmortemId] }

    override fun forIncident(incidentId: UUID): Postmortem? =
        synchronized(this) { postmortems.values.firstOrNull { it.incidentId == incidentId } }

    override fun update(
        postmortem: Postmortem,
        expectedRevision: Long,
    ): Boolean =
        synchronized(this) {
            if (postmortems[postmortem.id]?.revision != expectedRevision) return false
            postmortems[postmortem.id] = postmortem
            true
        }

    override fun search(
        filter: PostmortemFilter,
        limit: Int,
    ): List<Postmortem> =
        synchronized(this) {
            postmortems.values
                .filter { filter.teamIds == null || it.teamId in filter.teamIds }
                .filter { filter.teamId == null || it.teamId == filter.teamId }
                .filter { filter.status == null || it.status == filter.status }
                .sortedByDescending { it.updatedAt }
                .take(limit)
        }
}

/** In-memory [RegenerationQueue] with the same semantics as the PostgreSQL one. */
class InMemoryRegenerationQueue : RegenerationQueue {
    private class Row(
        var requested: Long,
        var done: Long,
        var dueAt: Instant,
        var leasedUntil: Instant?,
    )

    private val rows = linkedMapOf<UUID, Row>()

    override fun request(
        incidentId: UUID,
        dueAt: Instant,
    ): Unit =
        synchronized(this) {
            val row = rows[incidentId]
            if (row == null) {
                rows[incidentId] = Row(1, 0, dueAt, null)
            } else {
                if (row.requested == row.done) row.dueAt = dueAt
                row.requested += 1
            }
        }

    override fun claimDue(
        now: Instant,
        leaseUntil: Instant,
        limit: Int,
    ): List<RegenerationClaim> =
        synchronized(this) {
            rows.entries
                .filter { (_, row) -> row.requested > row.done && !row.dueAt.isAfter(now) && row.leasedUntil?.isAfter(now) != true }
                .sortedBy { it.value.dueAt }
                .take(limit)
                .map { (incidentId, row) ->
                    row.leasedUntil = leaseUntil
                    RegenerationClaim(incidentId, row.requested)
                }
        }

    override fun finish(claim: RegenerationClaim): Unit =
        synchronized(this) {
            val row = rows[claim.incidentId] ?: return
            row.done = maxOf(row.done, claim.ticket)
            row.leasedUntil = null
            if (row.requested == row.done) rows.remove(claim.incidentId)
        }

    /** Whether the incident has a pending (not yet covered) request. */
    fun isPending(incidentId: UUID): Boolean = synchronized(this) { rows[incidentId]?.let { it.requested > it.done } == true }
}

class DirectPostmortemTransactions : PostmortemTransactions {
    override fun <T> run(block: () -> T): T = block()
}
