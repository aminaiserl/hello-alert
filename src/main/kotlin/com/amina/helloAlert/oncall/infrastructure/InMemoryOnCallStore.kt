package com.amina.helloAlert.oncall.infrastructure

import com.amina.helloAlert.oncall.application.OnCallOverride
import com.amina.helloAlert.oncall.application.OnCallStore
import com.amina.helloAlert.oncall.application.TeamOnCallSettings
import com.amina.helloAlert.oncall.domain.Rotation
import java.time.Instant
import java.util.UUID

/**
 * In-memory [OnCallStore] for fast unit tests in any module. Build an `OnCallScheduling` on top of it
 * (with `InMemoryTeamAccess` and `InMemoryUsers`) to get an in-memory `OnCallDirectory`.
 */
class InMemoryOnCallStore : OnCallStore {
    private val settings = mutableMapOf<UUID, TeamOnCallSettings>()
    private val rotations = mutableMapOf<UUID, Rotation>()

    /** Active overrides in insertion order. */
    private val overrides = mutableListOf<OnCallOverride>()

    override fun settings(teamId: UUID): TeamOnCallSettings? = synchronized(this) { settings[teamId] }

    override fun saveSettings(
        teamId: UUID,
        settings: TeamOnCallSettings,
        at: Instant,
    ): Unit = synchronized(this) { this.settings[teamId] = settings }

    override fun rotation(teamId: UUID): Rotation? = synchronized(this) { rotations[teamId] }

    override fun saveRotation(
        teamId: UUID,
        rotation: Rotation,
        at: Instant,
    ): Unit = synchronized(this) { rotations[teamId] = rotation.copy(userIds = rotation.userIds.toList()) }

    override fun insertOverride(override: OnCallOverride): Unit = synchronized(this) { overrides += override }

    override fun findOverride(
        teamId: UUID,
        overrideId: UUID,
    ): OnCallOverride? = synchronized(this) { overrides.firstOrNull { it.id == overrideId && it.teamId == teamId } }

    override fun deleteOverride(
        teamId: UUID,
        overrideId: UUID,
        at: Instant,
    ): Boolean = synchronized(this) { overrides.removeIf { it.id == overrideId && it.teamId == teamId } }

    override fun overrides(
        teamId: UUID,
        from: Instant,
        to: Instant,
    ): List<OnCallOverride> =
        synchronized(this) {
            // A stable sort keeps insertion order among overrides created at the same instant.
            overrides
                .filter { it.teamId == teamId && it.startsAt < to && it.endsAt > from }
                .sortedBy { it.createdAt }
        }
}
