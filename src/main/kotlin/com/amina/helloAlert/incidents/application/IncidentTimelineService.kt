package com.amina.helloAlert.incidents.application

import com.amina.helloAlert.incidents.application.events.IncidentTimelineChanged
import com.amina.helloAlert.shared.api.ValidationFailed
import java.util.UUID

/**
 * The module's [IncidentTimeline]: validates the entry, appends it and publishes [IncidentTimelineChanged] in
 * the same transaction (delivered to `AFTER_COMMIT` listeners once it commits).
 */
class IncidentTimelineService(
    /** The team of an existing incident, or null. */
    private val teamOf: (UUID) -> UUID?,
    private val store: TimelineStore,
    private val events: IncidentEventPublisher,
    private val transactions: IncidentTransactions,
) : IncidentTimeline {
    override fun append(
        incidentId: UUID,
        entry: NewTimelineEntry,
    ): TimelineEntry {
        val teamId = teamOf(incidentId) ?: throw IncidentNotFound()
        val problem =
            when {
                entry.type.isBlank() || entry.type.length > MAX_TYPE_LENGTH ->
                    "A timeline entry needs a type of at most $MAX_TYPE_LENGTH characters"
                entry.summary.isBlank() -> "A timeline entry needs a summary"
                else -> null
            }
        if (problem != null) throw InvalidTimelineEntry(problem)
        return transactions.run {
            store.append(incidentId, entry).also { events.publish(IncidentTimelineChanged(incidentId, teamId, it.id)) }
        }
    }

    override fun list(incidentId: UUID): List<TimelineEntry> = store.list(incidentId)

    companion object {
        const val MAX_TYPE_LENGTH = 60
    }
}

class InvalidTimelineEntry(
    message: String,
) : ValidationFailed("INVALID_TIMELINE_ENTRY", message)
