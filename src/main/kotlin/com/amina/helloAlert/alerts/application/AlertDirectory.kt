package com.amina.helloAlert.alerts.application

import com.amina.helloAlert.alerts.domain.Alert
import java.util.UUID

/**
 * Public alerts API used by other modules (incidents link alerts and close them with the incident).
 * No authorization: callers are trusted modules that authorize the actor themselves.
 */
interface AlertDirectory {
    fun find(alertId: UUID): Alert?

    /** The alerts among [alertIds]; unknown ids are skipped. */
    fun findAll(alertIds: Collection<UUID>): List<Alert>

    /**
     * Closes every alert among [alertIds] that is not closed yet (from any state), on behalf of [actorId],
     * records a CLOSED event with [note] and cancels pending escalation. Returns the alerts it closed.
     */
    fun closeForIncident(
        alertIds: Collection<UUID>,
        actorId: UUID,
        note: String,
    ): List<Alert>
}
