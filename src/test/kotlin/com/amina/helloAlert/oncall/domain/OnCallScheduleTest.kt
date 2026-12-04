package com.amina.helloAlert.oncall.domain

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import java.time.DayOfWeek
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.UUID

class OnCallScheduleTest {
    private val alice = UUID.fromString("00000000-0000-0000-0000-00000000000a")
    private val bob = UUID.fromString("00000000-0000-0000-0000-00000000000b")
    private val carol = UUID.fromString("00000000-0000-0000-0000-00000000000c")
    private val dave = UUID.fromString("00000000-0000-0000-0000-00000000000d")
    private val everyone = setOf(alice, bob, carol, dave)

    private val utcMonday9 = Handoff(ZoneOffset.UTC, DayOfWeek.MONDAY, LocalTime.of(9, 0))

    private fun i(value: String) = Instant.parse(value)

    private fun rotationShift(
        userId: UUID,
        startsAt: String,
        endsAt: String,
    ) = Shift(userId, i(startsAt), i(endsAt), ShiftSource.ROTATION, null)

    private fun overrideShift(
        override: Override,
        startsAt: String,
        endsAt: String,
    ) = Shift(override.userId, i(startsAt), i(endsAt), ShiftSource.OVERRIDE, override.id)

    private fun override(
        userId: UUID,
        startsAt: String,
        endsAt: String,
    ) = Override(UUID.randomUUID(), userId, i(startsAt), i(endsAt))

    private fun schedule(
        handoff: Handoff = utcMonday9,
        userIds: List<UUID> = listOf(alice, bob, carol),
        startDate: LocalDate = LocalDate.parse("2026-12-07"),
        members: Set<UUID> = everyone,
    ) = OnCallSchedule(handoff, Rotation(userIds, startDate), members)

    @Nested
    inner class RotationOrder {
        @Test
        fun `the first shift starts at the first handoff on the start date and the responder changes every week`() {
            val schedule = schedule()

            assertEquals(rotationShift(alice, "2026-12-07T09:00:00Z", "2026-12-14T09:00:00Z"), schedule.at(i("2026-12-07T09:00:00Z")))
            assertEquals(alice, schedule.at(i("2026-12-14T08:59:59Z"))?.userId)
            assertEquals(rotationShift(bob, "2026-12-14T09:00:00Z", "2026-12-21T09:00:00Z"), schedule.at(i("2026-12-14T09:00:00Z")))
            assertEquals(carol, schedule.at(i("2026-12-24T12:00:00Z"))?.userId)
        }

        @Test
        fun `keeps cycling through the order`() {
            val schedule = schedule()

            assertEquals(alice, schedule.at(i("2026-12-28T09:00:00Z"))?.userId)
            assertEquals(bob, schedule.at(i("2027-01-04T09:00:00Z"))?.userId)
            assertEquals(alice, schedule.at(i("2027-12-20T09:00:00Z"))?.userId)
        }

        @Test
        fun `nobody is on call before the rotation starts`() {
            val schedule = schedule()

            assertNull(schedule.at(i("2026-12-07T08:59:59Z")))
            assertNull(schedule.at(i("2026-11-30T12:00:00Z")))
        }

        @Test
        fun `a start date that is not a handoff day starts at the next handoff`() {
            val schedule = schedule(startDate = LocalDate.parse("2026-12-09"))

            assertNull(schedule.at(i("2026-12-10T12:00:00Z")))
            assertEquals(rotationShift(alice, "2026-12-14T09:00:00Z", "2026-12-21T09:00:00Z"), schedule.at(i("2026-12-14T09:00:00Z")))
        }

        @Test
        fun `a start date on the handoff day but after the handoff time still starts that day`() {
            val schedule = schedule(startDate = LocalDate.parse("2026-12-07"))

            assertEquals(alice, schedule.at(i("2026-12-07T23:00:00Z"))?.userId)
        }

        @Test
        fun `skips users who are no longer team members`() {
            val schedule = schedule(members = setOf(alice, carol))

            assertEquals(alice, schedule.at(i("2026-12-07T09:00:00Z"))?.userId)
            assertEquals(carol, schedule.at(i("2026-12-14T09:00:00Z"))?.userId)
            assertEquals(alice, schedule.at(i("2026-12-21T09:00:00Z"))?.userId)
        }

        @Test
        fun `an empty rotation has nobody on call`() {
            val schedule = schedule(userIds = emptyList())

            assertNull(schedule.at(i("2026-12-08T09:00:00Z")))
            assertEquals(emptyList<Shift>(), schedule.shifts(i("2026-12-07T00:00:00Z"), i("2027-01-07T00:00:00Z"), emptyList()))
        }

        @Test
        fun `a rotation whose members all left has nobody on call`() {
            val schedule = schedule(members = setOf(dave))

            assertNull(schedule.at(i("2026-12-08T09:00:00Z")))
            assertEquals(emptyList<Shift>(), schedule.shifts(i("2026-12-07T00:00:00Z"), i("2027-01-07T00:00:00Z"), emptyList()))
        }

        @Test
        fun `no rotation at all has nobody on call`() {
            val schedule = OnCallSchedule(utcMonday9, null, everyone)

            assertNull(schedule.at(i("2026-12-08T09:00:00Z")))
        }

        @Test
        fun `a single responder is on call every week`() {
            val schedule = schedule(userIds = listOf(bob))

            assertEquals(
                listOf(
                    rotationShift(bob, "2026-12-07T09:00:00Z", "2026-12-14T09:00:00Z"),
                    rotationShift(bob, "2026-12-14T09:00:00Z", "2026-12-21T09:00:00Z"),
                ),
                schedule.shifts(i("2026-12-07T09:00:00Z"), i("2026-12-21T09:00:00Z"), emptyList()),
            )
        }

        @Test
        fun `lists the shifts touching a range with their true boundaries`() {
            val schedule = schedule()

            assertEquals(
                listOf(
                    rotationShift(alice, "2026-12-07T09:00:00Z", "2026-12-14T09:00:00Z"),
                    rotationShift(bob, "2026-12-14T09:00:00Z", "2026-12-21T09:00:00Z"),
                    rotationShift(carol, "2026-12-21T09:00:00Z", "2026-12-28T09:00:00Z"),
                ),
                schedule.shifts(i("2026-12-10T00:00:00Z"), i("2026-12-21T09:00:01Z"), emptyList()),
            )
        }

        @Test
        fun `a range ending exactly at a handoff excludes the next shift`() {
            val schedule = schedule()

            assertEquals(
                listOf(alice),
                schedule.shifts(i("2026-12-07T09:00:00Z"), i("2026-12-14T09:00:00Z"), emptyList()).map { it.userId },
            )
        }
    }

    @Nested
    inner class TimezonesAndDaylightSaving {
        private val berlin = ZoneId.of("Europe/Berlin")
        private val newYork = ZoneId.of("America/New_York")

        @Test
        fun `the handoff follows the local wall clock in the team timezone`() {
            val schedule =
                schedule(handoff = Handoff(berlin, DayOfWeek.MONDAY, LocalTime.of(9, 0)), startDate = LocalDate.parse("2026-12-07"))

            // 09:00 CET is 08:00 UTC.
            assertEquals(rotationShift(alice, "2026-12-07T08:00:00Z", "2026-12-14T08:00:00Z"), schedule.at(i("2026-12-07T08:00:00Z")))
            assertNull(schedule.at(i("2026-12-07T07:59:59Z")))
        }

        @Test
        fun `a weekly 09 00 handoff stays at 09 00 local across the spring-forward change`() {
            val schedule =
                schedule(handoff = Handoff(berlin, DayOfWeek.MONDAY, LocalTime.of(9, 0)), startDate = LocalDate.parse("2027-03-22"))

            // 22 March is CET (UTC+1), 29 March is CEST (UTC+2): the shift is one hour shorter.
            val shift = schedule.at(i("2027-03-25T12:00:00Z"))!!
            assertEquals(i("2027-03-22T08:00:00Z"), shift.startsAt)
            assertEquals(i("2027-03-29T07:00:00Z"), shift.endsAt)
            assertEquals(Duration.ofHours(167), Duration.between(shift.startsAt, shift.endsAt))
        }

        @Test
        fun `a weekly 09 00 handoff stays at 09 00 local across the fall-back change`() {
            val schedule =
                schedule(handoff = Handoff(berlin, DayOfWeek.MONDAY, LocalTime.of(9, 0)), startDate = LocalDate.parse("2027-10-25"))

            val shift = schedule.at(i("2027-10-28T12:00:00Z"))!!
            assertEquals(i("2027-10-25T07:00:00Z"), shift.startsAt)
            assertEquals(i("2027-11-01T08:00:00Z"), shift.endsAt)
            assertEquals(Duration.ofHours(169), Duration.between(shift.startsAt, shift.endsAt))
        }

        @Test
        fun `a handoff at 02 30 on the spring-forward day moves to 03 30 local, the end of the gap`() {
            // 28 March 2027: Berlin clocks jump from 02:00 CET to 03:00 CEST, so 02:30 does not exist.
            val schedule =
                schedule(handoff = Handoff(berlin, DayOfWeek.SUNDAY, LocalTime.of(2, 30)), startDate = LocalDate.parse("2027-03-21"))

            assertEquals(rotationShift(alice, "2027-03-21T01:30:00Z", "2027-03-28T01:30:00Z"), schedule.at(i("2027-03-28T01:29:59Z")))
            assertEquals(rotationShift(bob, "2027-03-28T01:30:00Z", "2027-04-04T00:30:00Z"), schedule.at(i("2027-03-28T01:30:00Z")))
            // 03:15 CEST is after the jump but before the moved handoff.
            assertEquals(alice, schedule.at(i("2027-03-28T01:15:00Z"))?.userId)
        }

        @Test
        fun `a handoff at 02 30 on the fall-back day happens at its first occurrence`() {
            // 31 October 2027: Berlin clocks go back from 03:00 CEST to 02:00 CET, so 02:30 happens twice.
            val schedule =
                schedule(handoff = Handoff(berlin, DayOfWeek.SUNDAY, LocalTime.of(2, 30)), startDate = LocalDate.parse("2027-10-24"))

            assertEquals(rotationShift(alice, "2027-10-24T00:30:00Z", "2027-10-31T00:30:00Z"), schedule.at(i("2027-10-31T00:29:59Z")))
            // The second 02:30 (CET, 01:30 UTC) is not another handoff.
            assertEquals(rotationShift(bob, "2027-10-31T00:30:00Z", "2027-11-07T01:30:00Z"), schedule.at(i("2027-10-31T01:30:00Z")))
        }

        @Test
        fun `America New_York spring-forward moves a 02 00 Sunday handoff to 03 00 EDT`() {
            // 14 March 2027: New York jumps from 02:00 EST to 03:00 EDT.
            val schedule =
                schedule(handoff = Handoff(newYork, DayOfWeek.SUNDAY, LocalTime.of(2, 0)), startDate = LocalDate.parse("2027-03-07"))

            assertEquals(rotationShift(alice, "2027-03-07T07:00:00Z", "2027-03-14T07:00:00Z"), schedule.at(i("2027-03-10T00:00:00Z")))
            assertEquals(rotationShift(bob, "2027-03-14T07:00:00Z", "2027-03-21T06:00:00Z"), schedule.at(i("2027-03-14T07:00:00Z")))
        }

        @Test
        fun `America New_York Friday evening handoff across the change`() {
            val schedule =
                schedule(handoff = Handoff(newYork, DayOfWeek.FRIDAY, LocalTime.of(17, 0)), startDate = LocalDate.parse("2027-03-12"))

            assertEquals(
                listOf(
                    rotationShift(alice, "2027-03-12T22:00:00Z", "2027-03-19T21:00:00Z"),
                    rotationShift(bob, "2027-03-19T21:00:00Z", "2027-03-26T21:00:00Z"),
                ),
                schedule.shifts(i("2027-03-13T00:00:00Z"), i("2027-03-20T00:00:00Z"), emptyList()),
            )
        }

        @Test
        fun `a handoff day is evaluated in the team timezone, not in UTC`() {
            // Monday 00:30 in Tokyo is Sunday 15:30 UTC.
            val tokyo = Handoff(ZoneId.of("Asia/Tokyo"), DayOfWeek.MONDAY, LocalTime.of(0, 30))
            val schedule = schedule(handoff = tokyo, startDate = LocalDate.parse("2026-12-07"))

            assertEquals(rotationShift(alice, "2026-12-06T15:30:00Z", "2026-12-13T15:30:00Z"), schedule.at(i("2026-12-06T15:30:00Z")))
        }
    }

    @Nested
    inner class Overrides {
        @Test
        fun `an override wins over the rotation and splits the rotation shift`() {
            val cover = override(dave, "2026-12-09T12:00:00Z", "2026-12-10T12:00:00Z")
            val schedule = schedule()

            assertEquals(
                listOf(
                    rotationShift(alice, "2026-12-07T09:00:00Z", "2026-12-09T12:00:00Z"),
                    overrideShift(cover, "2026-12-09T12:00:00Z", "2026-12-10T12:00:00Z"),
                    rotationShift(alice, "2026-12-10T12:00:00Z", "2026-12-14T09:00:00Z"),
                ),
                schedule.shifts(i("2026-12-07T09:00:00Z"), i("2026-12-14T09:00:00Z"), listOf(cover)),
            )
            assertEquals(
                overrideShift(cover, "2026-12-09T12:00:00Z", "2026-12-10T12:00:00Z"),
                schedule.at(i("2026-12-09T12:00:00Z"), listOf(cover)),
            )
            assertEquals(
                rotationShift(alice, "2026-12-10T12:00:00Z", "2026-12-14T09:00:00Z"),
                schedule.at(i("2026-12-10T12:00:00Z"), listOf(cover)),
            )
        }

        @Test
        fun `an override spanning a handoff covers both rotation shifts`() {
            val cover = override(dave, "2026-12-13T00:00:00Z", "2026-12-15T00:00:00Z")

            assertEquals(
                listOf(
                    rotationShift(alice, "2026-12-07T09:00:00Z", "2026-12-13T00:00:00Z"),
                    overrideShift(cover, "2026-12-13T00:00:00Z", "2026-12-15T00:00:00Z"),
                    rotationShift(bob, "2026-12-15T00:00:00Z", "2026-12-21T09:00:00Z"),
                ),
                schedule().shifts(i("2026-12-07T09:00:00Z"), i("2026-12-21T09:00:00Z"), listOf(cover)),
            )
        }

        @Test
        fun `the latest created override wins where overrides overlap`() {
            val older = override(dave, "2026-12-08T00:00:00Z", "2026-12-11T00:00:00Z")
            val newer = override(bob, "2026-12-09T00:00:00Z", "2026-12-10T00:00:00Z")

            assertEquals(
                listOf(
                    rotationShift(alice, "2026-12-07T09:00:00Z", "2026-12-08T00:00:00Z"),
                    overrideShift(older, "2026-12-08T00:00:00Z", "2026-12-09T00:00:00Z"),
                    overrideShift(newer, "2026-12-09T00:00:00Z", "2026-12-10T00:00:00Z"),
                    overrideShift(older, "2026-12-10T00:00:00Z", "2026-12-11T00:00:00Z"),
                    rotationShift(alice, "2026-12-11T00:00:00Z", "2026-12-14T09:00:00Z"),
                ),
                schedule().shifts(i("2026-12-07T09:00:00Z"), i("2026-12-14T09:00:00Z"), listOf(older, newer)),
            )
        }

        @Test
        fun `an older override created first is hidden by a newer one that covers it completely`() {
            val older = override(dave, "2026-12-09T00:00:00Z", "2026-12-10T00:00:00Z")
            val newer = override(bob, "2026-12-08T00:00:00Z", "2026-12-11T00:00:00Z")

            assertEquals(
                listOf(bob),
                schedule().shifts(i("2026-12-08T00:00:00Z"), i("2026-12-11T00:00:00Z"), listOf(older, newer)).map { it.userId },
            )
        }

        @Test
        fun `an override for someone who left the team is ignored`() {
            val stale = override(dave, "2026-12-09T00:00:00Z", "2026-12-10T00:00:00Z")
            val schedule = schedule(members = setOf(alice, bob, carol))

            assertEquals(
                rotationShift(alice, "2026-12-07T09:00:00Z", "2026-12-14T09:00:00Z"),
                schedule.at(i("2026-12-09T12:00:00Z"), listOf(stale)),
            )
        }

        @Test
        fun `an override covers a team without a rotation`() {
            val cover = override(dave, "2026-12-09T00:00:00Z", "2026-12-10T00:00:00Z")
            val schedule = OnCallSchedule(utcMonday9, null, everyone)

            assertEquals(
                listOf(overrideShift(cover, "2026-12-09T00:00:00Z", "2026-12-10T00:00:00Z")),
                schedule.shifts(i("2026-12-01T00:00:00Z"), i("2026-12-31T00:00:00Z"), listOf(cover)),
            )
            assertNull(schedule.at(i("2026-12-10T00:00:00Z"), listOf(cover)))
        }

        @Test
        fun `an override keeps its true boundaries when the range only touches it`() {
            val vacation = override(dave, "2026-12-01T00:00:00Z", "2026-12-20T00:00:00Z")
            val inside = override(carol, "2026-12-03T00:00:00Z", "2026-12-04T00:00:00Z")
            val schedule = schedule()

            assertEquals(
                listOf(
                    overrideShift(vacation, "2026-12-04T00:00:00Z", "2026-12-20T00:00:00Z"),
                    rotationShift(bob, "2026-12-20T00:00:00Z", "2026-12-21T09:00:00Z"),
                ),
                schedule.shifts(i("2026-12-10T00:00:00Z"), i("2026-12-20T12:00:00Z"), listOf(vacation, inside)),
            )
        }

        @Test
        fun `the window to load overrides for covers every source extent touching the range`() {
            val vacation = override(dave, "2026-11-01T00:00:00Z", "2026-12-20T00:00:00Z")

            val window = schedule().window(i("2026-12-10T00:00:00Z"), i("2026-12-15T00:00:00Z"), listOf(vacation))

            assertEquals(i("2026-11-01T00:00:00Z"), window.first)
            assertEquals(i("2026-12-21T09:00:00Z"), window.second)
        }
    }
}
