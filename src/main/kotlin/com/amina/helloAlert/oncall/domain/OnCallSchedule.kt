package com.amina.helloAlert.oncall.domain

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters
import java.util.UUID

/**
 * The weekly handoff: every [day] at [time] on the local wall clock of [zone].
 *
 * Daylight saving: a handoff time that does not exist on a spring-forward day moves forward by the
 * length of the gap (02:30 becomes 03:30 in Europe/Berlin); a handoff time that happens twice on a
 * fall-back day happens at its first occurrence. Shifts around a change are therefore an hour shorter
 * or longer than a week.
 */
data class Handoff(
    val zone: ZoneId,
    val day: DayOfWeek,
    val time: LocalTime,
) {
    /** The handoff instant on [date] (which should be a [day]). */
    fun on(date: LocalDate): Instant = ZonedDateTime.of(date, time, zone).toInstant()

    /** The date of the latest handoff at or before [instant]. */
    fun latestDateAtOrBefore(instant: Instant): LocalDate {
        val candidate = instant.atZone(zone).toLocalDate().with(TemporalAdjusters.previousOrSame(day))
        return if (on(candidate).isAfter(instant)) candidate.minusWeeks(1) else candidate
    }
}

/** An ordered list of responders; shift 0 starts at the first handoff on or after [startDate]. */
data class Rotation(
    val userIds: List<UUID>,
    val startDate: LocalDate,
)

/** A one-off assignment of [userId] for `[startsAt, endsAt)`. */
data class Override(
    val id: UUID,
    val userId: UUID,
    val startsAt: Instant,
    val endsAt: Instant,
)

enum class ShiftSource { ROTATION, OVERRIDE }

/** One stretch of time `[startsAt, endsAt)` during which [userId] is the primary responder. */
data class Shift(
    val userId: UUID,
    val startsAt: Instant,
    val endsAt: Instant,
    val source: ShiftSource,
    val overrideId: UUID?,
)

/**
 * The on-call schedule of a team as a pure function of its handoff settings, its rotation and its
 * current [members]. It is a forecast, not history: it always uses the current order and membership.
 *
 * - Rotation shift k (counted in weeks from the first handoff on or after the start date) goes to
 *   `eligible[k mod n]`, where `eligible` are the rotation's users that are still team members.
 * - Overrides win over the rotation. Overrides are given in creation order; where they overlap, the
 *   latest created wins. Overrides for users who are no longer members are ignored.
 */
class OnCallSchedule(
    private val handoff: Handoff,
    rotation: Rotation?,
    private val members: Set<UUID>,
) {
    private val eligible: List<UUID> =
        rotation
            ?.userIds
            .orEmpty()
            .filter { it in members }
            .distinct()
    private val firstHandoffDate: LocalDate? = rotation?.startDate?.with(TemporalAdjusters.nextOrSame(handoff.day))

    /** The shift covering [instant], or null if nobody is on call. */
    fun at(
        instant: Instant,
        overrides: List<Override> = emptyList(),
    ): Shift? = shifts(instant, instant.plusNanos(1), overrides).firstOrNull { !it.startsAt.isAfter(instant) && it.endsAt.isAfter(instant) }

    /**
     * The shifts overlapping `[from, to)`, ordered by start, with their true (unclipped) boundaries.
     * [overrides] must contain every override overlapping [window] of the same range.
     */
    fun shifts(
        from: Instant,
        to: Instant,
        overrides: List<Override>,
    ): List<Shift> {
        if (!to.isAfter(from)) return emptyList()
        val (start, end) = window(from, to, overrides)
        val activeOverrides = overrides.filter { it.userId in members && it.startsAt < end && it.endsAt > start && it.startsAt < it.endsAt }
        val rotationShifts = rotationShifts(start, end)
        val boundaries =
            (
                listOf(start, end) + rotationShifts.flatMap { listOf(it.startsAt, it.endsAt) } +
                    activeOverrides.flatMap { listOf(it.startsAt, it.endsAt) }
            ).filter { it in start..end }
                .distinct()
                .sorted()

        val merged = mutableListOf<Pair<Shift, Any>>()
        boundaries.zipWithNext().forEach { (a, b) ->
            val piece = pieceAt(a, b, activeOverrides, rotationShifts) ?: return@forEach
            val last = merged.lastOrNull()
            if (last != null && last.second == piece.second && last.first.endsAt == a) {
                merged[merged.lastIndex] = last.first.copy(endsAt = b) to last.second
            } else {
                merged += piece
            }
        }
        return merged.map { it.first }.filter { it.endsAt > from && it.startsAt < to }
    }

    /**
     * The range whose overrides decide the shifts overlapping `[from, to)`: it covers the rotation
     * shifts containing both ends and every given override overlapping the range. Load the overrides
     * overlapping `[from, to)`, call this, then load the overrides overlapping the result.
     */
    fun window(
        from: Instant,
        to: Instant,
        overrides: List<Override>,
    ): Pair<Instant, Instant> {
        val touching = overrides.filter { it.startsAt < to && it.endsAt > from }
        val start = (listOf(from, handoff.on(handoff.latestDateAtOrBefore(from))) + touching.map { it.startsAt }).min()
        val end = (listOf(to, handoff.on(handoff.latestDateAtOrBefore(to).plusWeeks(1))) + touching.map { it.endsAt }).max()
        return start to end
    }

    private fun pieceAt(
        a: Instant,
        b: Instant,
        overrides: List<Override>,
        rotationShifts: List<Shift>,
    ): Pair<Shift, Any>? {
        val override = overrides.lastOrNull { it.startsAt <= a && it.endsAt >= b }
        if (override != null) return Shift(override.userId, a, b, ShiftSource.OVERRIDE, override.id) to override.id
        val shift = rotationShifts.firstOrNull { it.startsAt <= a && it.endsAt >= b } ?: return null
        return shift.copy(startsAt = a, endsAt = b) to shift.startsAt
    }

    private fun rotationShifts(
        start: Instant,
        end: Instant,
    ): List<Shift> {
        val first = firstHandoffDate ?: return emptyList()
        if (eligible.isEmpty()) return emptyList()
        val shifts = mutableListOf<Shift>()
        var date = maxOf(handoff.latestDateAtOrBefore(start), first)
        while (handoff.on(date) < end) {
            val index = ChronoUnit.DAYS.between(first, date) / DAYS_PER_WEEK
            val userId = eligible[Math.floorMod(index, eligible.size.toLong()).toInt()]
            shifts += Shift(userId, handoff.on(date), handoff.on(date.plusWeeks(1)), ShiftSource.ROTATION, null)
            date = date.plusWeeks(1)
        }
        return shifts
    }

    private companion object {
        const val DAYS_PER_WEEK = 7L
    }
}
