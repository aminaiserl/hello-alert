package com.amina.helloAlert.oncall.application

import com.amina.helloAlert.oncall.domain.Handoff
import java.time.DayOfWeek
import java.time.Duration
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.util.UUID

/**
 * Public oncall API used by other modules (alerts route new alerts to the current responder and use
 * the acknowledgement timeout for escalation). No authorization: callers are trusted modules.
 */
interface OnCallDirectory {
    /** The primary responder on call for [teamId] at [at]: override first, then rotation. Null if none. */
    fun currentResponder(
        teamId: UUID,
        at: Instant,
    ): OnCallAssignment?

    /** The team's settings, or [TeamOnCallSettings.DEFAULT] if never configured (or the team is unknown). */
    fun settings(teamId: UUID): TeamOnCallSettings
}

/** [userId] is on call during `[startsAt, endsAt)`; the bounds are those of the current stretch, cut by overrides. */
data class OnCallAssignment(
    val userId: UUID,
    val startsAt: Instant,
    val endsAt: Instant,
    val source: Source,
) {
    enum class Source { ROTATION, OVERRIDE }
}

data class TeamOnCallSettings(
    val timezone: ZoneId,
    val handoffDay: DayOfWeek,
    val handoffTime: LocalTime,
    val ackTimeout: Duration,
) {
    fun handoff() = Handoff(timezone, handoffDay, handoffTime)

    companion object {
        /** Monday 09:00 UTC handoff, 10 minute acknowledgement timeout. */
        val DEFAULT = TeamOnCallSettings(ZoneId.of("UTC"), DayOfWeek.MONDAY, LocalTime.of(9, 0), Duration.ofMinutes(10))
    }
}
