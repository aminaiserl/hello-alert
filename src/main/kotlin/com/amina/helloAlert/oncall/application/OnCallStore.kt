package com.amina.helloAlert.oncall.application

import com.amina.helloAlert.oncall.domain.Override
import com.amina.helloAlert.oncall.domain.Rotation
import java.time.Instant
import java.util.UUID

/** A stored override: [userId] is on call during `[startsAt, endsAt)`, created by [createdBy]. */
data class OnCallOverride(
    val id: UUID,
    val teamId: UUID,
    val userId: UUID,
    val startsAt: Instant,
    val endsAt: Instant,
    val createdBy: UUID,
    val createdAt: Instant,
) {
    fun toDomain() = Override(id, userId, startsAt, endsAt)
}

/** Persistence port of the oncall module. Deleted overrides are invisible. */
interface OnCallStore {
    /** The saved settings, or null if the team never configured them. */
    fun settings(teamId: UUID): TeamOnCallSettings?

    fun saveSettings(
        teamId: UUID,
        settings: TeamOnCallSettings,
        at: Instant,
    )

    /** The saved rotation (user ids in order), or null if none was ever saved. */
    fun rotation(teamId: UUID): Rotation?

    /** Replaces the team's rotation. */
    fun saveRotation(
        teamId: UUID,
        rotation: Rotation,
        at: Instant,
    )

    fun insertOverride(override: OnCallOverride)

    fun findOverride(
        teamId: UUID,
        overrideId: UUID,
    ): OnCallOverride?

    /** Soft-deletes the override. False if the team has no such override. */
    fun deleteOverride(
        teamId: UUID,
        overrideId: UUID,
        at: Instant,
    ): Boolean

    /** The team's overrides overlapping `[from, to)`, in creation order (oldest first; ties by insertion). */
    fun overrides(
        teamId: UUID,
        from: Instant,
        to: Instant,
    ): List<OnCallOverride>
}
