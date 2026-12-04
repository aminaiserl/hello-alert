package com.amina.helloAlert.oncall.application

import com.amina.helloAlert.identity.application.Actor
import com.amina.helloAlert.identity.application.TeamAccess
import com.amina.helloAlert.identity.application.TeamAuthorization
import com.amina.helloAlert.identity.application.UserDirectory
import com.amina.helloAlert.oncall.domain.OnCallRules
import com.amina.helloAlert.oncall.domain.OnCallSchedule
import com.amina.helloAlert.oncall.domain.Rotation
import com.amina.helloAlert.oncall.domain.Shift
import com.amina.helloAlert.oncall.domain.ShiftSource
import com.amina.helloAlert.shared.api.NotFound
import com.amina.helloAlert.shared.api.ValidationFailed
import java.time.Clock
import java.time.DayOfWeek
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.util.UUID

data class SettingsDraft(
    val timezone: String,
    val handoffDay: DayOfWeek,
    val handoffTime: String,
    val ackTimeoutMinutes: Int,
)

data class SettingsView(
    val settings: TeamOnCallSettings,
    /** False while the team still uses [TeamOnCallSettings.DEFAULT]. */
    val configured: Boolean,
)

data class RotationDraft(
    val userIds: List<UUID>,
    val startDate: LocalDate,
)

/** The stored order; users who left the team stay listed with `active = false` and are skipped. */
data class RotationView(
    val startDate: LocalDate?,
    val entries: List<RotationEntry>,
)

data class RotationEntry(
    val userId: UUID,
    /** Null if the user account was deactivated. */
    val fullName: String?,
    val active: Boolean,
)

data class OverrideDraft(
    val userId: UUID,
    val startsAt: Instant,
    val endsAt: Instant,
)

data class OverrideView(
    val override: OnCallOverride,
    val fullName: String?,
)

data class ShiftView(
    val userId: UUID,
    val fullName: String,
    val startsAt: Instant,
    val endsAt: Instant,
    val source: OnCallAssignment.Source,
    val overrideId: UUID?,
)

/**
 * On-call use cases. Team members read the schedule; the team owner or the administrator manages
 * settings, rotation and overrides. Also the module's [OnCallDirectory] for other modules.
 */
class OnCallScheduling(
    private val store: OnCallStore,
    private val authorization: TeamAuthorization,
    private val teamAccess: TeamAccess,
    private val users: UserDirectory,
    private val clock: Clock,
) : OnCallDirectory {
    override fun currentResponder(
        teamId: UUID,
        at: Instant,
    ): OnCallAssignment? = shiftAt(teamId, at)?.let { OnCallAssignment(it.userId, it.startsAt, it.endsAt, it.source.toSource()) }

    override fun settings(teamId: UUID): TeamOnCallSettings = store.settings(teamId) ?: TeamOnCallSettings.DEFAULT

    fun settings(
        actor: Actor,
        teamId: UUID,
    ): SettingsView {
        authorization.requireMember(actor, teamId)
        return store.settings(teamId)?.let { SettingsView(it, true) } ?: SettingsView(TeamOnCallSettings.DEFAULT, false)
    }

    fun updateSettings(
        actor: Actor,
        teamId: UUID,
        draft: SettingsDraft,
    ): SettingsView {
        authorization.requireOwner(actor, teamId)
        val timezone =
            OnCallRules.parseTimezone(draft.timezone)
                ?: throw InvalidOnCallSettings("The timezone must be an IANA name such as Europe/Berlin")
        val time = OnCallRules.parseHandoffTime(draft.handoffTime) ?: throw InvalidOnCallSettings("The handoff time must look like 09:00")
        OnCallRules.ackTimeoutProblem(draft.ackTimeoutMinutes)?.let { throw InvalidOnCallSettings(it) }
        val settings = TeamOnCallSettings(timezone, draft.handoffDay, time, Duration.ofMinutes(draft.ackTimeoutMinutes.toLong()))
        store.saveSettings(teamId, settings, clock.instant())
        return SettingsView(settings, true)
    }

    fun rotation(
        actor: Actor,
        teamId: UUID,
    ): RotationView {
        authorization.requireMember(actor, teamId)
        val rotation = store.rotation(teamId) ?: return RotationView(null, emptyList())
        val memberIds = memberNames(teamId).keys
        val names = users.findAll(rotation.userIds).associate { it.id to it.fullName }
        return RotationView(rotation.startDate, rotation.userIds.map { RotationEntry(it, names[it], it in memberIds) })
    }

    /** Replaces the order; it applies at once, from the current shift on (the calendar is a forecast). */
    fun updateRotation(
        actor: Actor,
        teamId: UUID,
        draft: RotationDraft,
    ): RotationView {
        authorization.requireOwner(actor, teamId)
        val memberIds = memberNames(teamId).keys
        if (draft.userIds.size >
            OnCallRules.MAX_ROTATION_SIZE
        ) {
            throw InvalidRotation("A rotation has at most ${OnCallRules.MAX_ROTATION_SIZE} people")
        }
        if (draft.userIds.toSet().size != draft.userIds.size) throw InvalidRotation("Each person appears in the rotation only once")
        if (!memberIds.containsAll(draft.userIds)) throw InvalidRotation("Only team members can be in the rotation")
        store.saveRotation(teamId, Rotation(draft.userIds, draft.startDate), clock.instant())
        return rotation(actor, teamId)
    }

    /** Overrides that have not ended yet, ordered by start. */
    fun overrides(
        actor: Actor,
        teamId: UUID,
    ): List<OverrideView> {
        authorization.requireMember(actor, teamId)
        val now = clock.instant()
        val overrides = store.overrides(teamId, now, now.plus(LISTING_HORIZON)).sortedWith(compareBy({ it.startsAt }, { it.createdAt }))
        val names = users.findAll(overrides.map { it.userId }.toSet()).associate { it.id to it.fullName }
        return overrides.map { OverrideView(it, names[it.userId]) }
    }

    fun createOverride(
        actor: Actor,
        teamId: UUID,
        draft: OverrideDraft,
    ): OverrideView {
        authorization.requireOwner(actor, teamId)
        val names = memberNames(teamId)
        val now = clock.instant()
        val problem =
            when {
                draft.userId !in names -> "Only team members can cover an override"
                !draft.endsAt.isAfter(draft.startsAt) -> "An override must end after it starts"
                !draft.endsAt.isAfter(now) -> "An override must end in the future"
                Duration.between(draft.startsAt, draft.endsAt) > OnCallRules.MAX_OVERRIDE_LENGTH -> "An override lasts at most 90 days"
                else -> null
            }
        if (problem != null) throw InvalidOverride(problem)
        val override = OnCallOverride(UUID.randomUUID(), teamId, draft.userId, draft.startsAt, draft.endsAt, actor.userId, now)
        store.insertOverride(override)
        return OverrideView(override, names[draft.userId])
    }

    fun deleteOverride(
        actor: Actor,
        teamId: UUID,
        overrideId: UUID,
    ) {
        authorization.requireOwner(actor, teamId)
        if (!store.deleteOverride(teamId, overrideId, clock.instant())) throw OverrideNotFound()
    }

    /** Shifts overlapping `[from, to)` (at most 90 days), with their true boundaries. */
    fun shifts(
        actor: Actor,
        teamId: UUID,
        from: Instant,
        to: Instant,
    ): List<ShiftView> {
        authorization.requireMember(actor, teamId)
        if (!to.isAfter(from)) throw InvalidShiftRange("The range must end after it starts")
        if (Duration.between(from, to) > OnCallRules.MAX_SHIFT_RANGE) throw InvalidShiftRange("The range covers at most 90 days")
        val names = memberNames(teamId)
        return computeShifts(teamId, names.keys, from, to).map { it.toView(names) }
    }

    /** The shift covering now, or null if nobody is on call. */
    fun current(
        actor: Actor,
        teamId: UUID,
    ): ShiftView? {
        authorization.requireMember(actor, teamId)
        val names = memberNames(teamId)
        return shiftAt(teamId, clock.instant(), names.keys)?.toView(names)
    }

    private fun shiftAt(
        teamId: UUID,
        at: Instant,
        members: Set<UUID> = memberNames(teamId).keys,
    ): Shift? = computeShifts(teamId, members, at, at.plusNanos(1)).firstOrNull { !it.startsAt.isAfter(at) && it.endsAt.isAfter(at) }

    private fun computeShifts(
        teamId: UUID,
        members: Set<UUID>,
        from: Instant,
        to: Instant,
    ): List<Shift> {
        val schedule = OnCallSchedule(settings(teamId).handoff(), store.rotation(teamId), members)
        val touching = store.overrides(teamId, from, to).map { it.toDomain() }
        val (start, end) = schedule.window(from, to, touching)
        return schedule.shifts(from, to, store.overrides(teamId, start, end).map { it.toDomain() })
    }

    private fun memberNames(teamId: UUID): Map<UUID, String> = teamAccess.membersOf(teamId).associate { it.userId to it.fullName }

    private fun Shift.toView(names: Map<UUID, String>) =
        ShiftView(userId, names.getValue(userId), startsAt, endsAt, source.toSource(), overrideId)

    private fun ShiftSource.toSource() =
        when (this) {
            ShiftSource.ROTATION -> OnCallAssignment.Source.ROTATION
            ShiftSource.OVERRIDE -> OnCallAssignment.Source.OVERRIDE
        }

    private companion object {
        val LISTING_HORIZON: Duration = Duration.ofDays(3650)
    }
}

class InvalidOnCallSettings(
    message: String,
) : ValidationFailed("INVALID_ONCALL_SETTINGS", message)

class InvalidRotation(
    message: String,
) : ValidationFailed("INVALID_ROTATION", message)

class InvalidOverride(
    message: String,
) : ValidationFailed("INVALID_OVERRIDE", message)

class InvalidShiftRange(
    message: String,
) : ValidationFailed("INVALID_SHIFT_RANGE", message)

class OverrideNotFound : NotFound("ONCALL_OVERRIDE_NOT_FOUND", "No such on-call override was found")
