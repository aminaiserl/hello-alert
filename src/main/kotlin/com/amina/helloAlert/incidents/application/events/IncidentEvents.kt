package com.amina.helloAlert.incidents.application.events

import com.amina.helloAlert.incidents.application.IncidentStatus
import java.util.UUID

/** Published after commit whenever a timeline entry is appended. Listen with `@TransactionalEventListener(phase = AFTER_COMMIT)`. */
data class IncidentTimelineChanged(
    val incidentId: UUID,
    val teamId: UUID,
    val entryId: UUID,
)

/** Published after commit on every incident status transition. */
data class IncidentStatusChanged(
    val incidentId: UUID,
    val teamId: UUID,
    val from: IncidentStatus,
    val to: IncidentStatus,
)
