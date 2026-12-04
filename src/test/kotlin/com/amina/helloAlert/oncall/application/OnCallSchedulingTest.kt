package com.amina.helloAlert.oncall.application

import com.amina.helloAlert.identity.application.Actor
import com.amina.helloAlert.identity.application.NotATeamMember
import com.amina.helloAlert.identity.application.NotATeamOwner
import com.amina.helloAlert.identity.application.TeamAuthorization
import com.amina.helloAlert.identity.application.TeamNotFound
import com.amina.helloAlert.identity.application.TeamRole
import com.amina.helloAlert.identity.infrastructure.InMemoryTeamAccess
import com.amina.helloAlert.identity.infrastructure.InMemoryUsers
import com.amina.helloAlert.oncall.application.OnCallAssignment.Source
import com.amina.helloAlert.oncall.infrastructure.InMemoryOnCallStore
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.time.Clock
import java.time.DayOfWeek
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.UUID

class OnCallSchedulingTest {
    // Friday 4 December 2026.
    private var now = Instant.parse("2026-12-04T10:00:00Z")
    private val clock =
        object : Clock() {
            override fun getZone() = ZoneOffset.UTC

            override fun withZone(zone: ZoneId?) = this

            override fun instant() = now
        }
    private val teamAccess = InMemoryTeamAccess()
    private val users = InMemoryUsers(teamAccess)
    private val store = InMemoryOnCallStore()
    private val oncall = OnCallScheduling(store, TeamAuthorization(teamAccess), teamAccess, users, clock)

    private val team = teamAccess.addTeam(name = "Payments")
    private val otherTeam = teamAccess.addTeam(name = "Search")
    private val owner = member("Olive Owner", TeamRole.OWNER)
    private val alice = member("Alice", TeamRole.RESPONDER)
    private val bob = member("Bob", TeamRole.RESPONDER)
    private val carol = member("Carol", TeamRole.RESPONDER)
    private val outsider = actor(teamAccess.addMember(otherTeam, TeamRole.OWNER))
    private val admin = actor(UUID.randomUUID(), isAdmin = true)

    private val monday = LocalDate.parse("2026-11-30")

    private fun member(
        name: String,
        role: TeamRole,
    ): Actor {
        val id = users.add("${UUID.randomUUID()}@example.com", name)
        teamAccess.addMember(team, role, userId = id, fullName = name)
        return actor(id)
    }

    private fun actor(
        userId: UUID,
        isAdmin: Boolean = false,
    ) = Actor(userId, "$userId@example.com", "User", isAdmin)

    private fun i(value: String) = Instant.parse(value)

    @Nested
    inner class Settings {
        @Test
        fun `a team that never configured on-call uses the defaults`() {
            val view = oncall.settings(alice, team)

            assertEquals(TeamOnCallSettings.DEFAULT, view.settings)
            assertFalse(view.configured)
            assertEquals(TeamOnCallSettings(ZoneId.of("UTC"), DayOfWeek.MONDAY, LocalTime.of(9, 0), Duration.ofMinutes(10)), view.settings)
            assertEquals(TeamOnCallSettings.DEFAULT, oncall.settings(team))
        }

        @Test
        fun `the owner configures timezone, handoff and acknowledgement timeout`() {
            val saved = oncall.updateSettings(owner, team, SettingsDraft(" Europe/Berlin ", DayOfWeek.WEDNESDAY, "14:30", 25))

            val expected = TeamOnCallSettings(ZoneId.of("Europe/Berlin"), DayOfWeek.WEDNESDAY, LocalTime.of(14, 30), Duration.ofMinutes(25))
            assertEquals(expected, saved.settings)
            assertTrue(saved.configured)
            assertEquals(expected, oncall.settings(alice, team).settings)
            assertEquals(expected, oncall.settings(team))
        }

        @Test
        fun `accepts the acknowledgement timeout bounds`() {
            assertEquals(
                Duration.ofMinutes(1),
                oncall.updateSettings(owner, team, SettingsDraft("UTC", DayOfWeek.MONDAY, "09:00", 1)).settings.ackTimeout,
            )
            assertEquals(
                Duration.ofMinutes(60),
                oncall.updateSettings(admin, team, SettingsDraft("UTC", DayOfWeek.MONDAY, "09:00", 60)).settings.ackTimeout,
            )
        }

        @Test
        fun `rejects invalid settings`() {
            listOf(
                SettingsDraft("Mars/Olympus", DayOfWeek.MONDAY, "09:00", 10),
                SettingsDraft("+02:00", DayOfWeek.MONDAY, "09:00", 10),
                SettingsDraft("", DayOfWeek.MONDAY, "09:00", 10),
                SettingsDraft("UTC", DayOfWeek.MONDAY, "25:00", 10),
                SettingsDraft("UTC", DayOfWeek.MONDAY, "nine", 10),
                SettingsDraft("UTC", DayOfWeek.MONDAY, "09:00", 0),
                SettingsDraft("UTC", DayOfWeek.MONDAY, "09:00", 61),
            ).forEach { draft ->
                val error = assertThrows<InvalidOnCallSettings> { oncall.updateSettings(owner, team, draft) }
                assertEquals("INVALID_ONCALL_SETTINGS", error.code)
            }
        }

        @Test
        fun `members read and only owners or the administrator change settings`() {
            val draft = SettingsDraft("UTC", DayOfWeek.MONDAY, "09:00", 10)

            assertThrows<NotATeamMember> { oncall.settings(outsider, team) }
            assertThrows<NotATeamOwner> { oncall.updateSettings(alice, team, draft) }
            assertThrows<NotATeamOwner> { oncall.updateSettings(outsider, team, draft) }
            assertThrows<TeamNotFound> { oncall.settings(admin, UUID.randomUUID()) }
        }
    }

    @Nested
    inner class RotationOrder {
        @Test
        fun `a team without a rotation has an empty one`() {
            assertEquals(RotationView(null, emptyList()), oncall.rotation(alice, team))
        }

        @Test
        fun `the owner sets the order and start date`() {
            val saved = oncall.updateRotation(owner, team, RotationDraft(listOf(carol.userId, alice.userId), monday))

            val expected =
                RotationView(monday, listOf(RotationEntry(carol.userId, "Carol", true), RotationEntry(alice.userId, "Alice", true)))
            assertEquals(expected, saved)
            assertEquals(expected, oncall.rotation(bob, team))
        }

        @Test
        fun `rejects users who are not team members and duplicates`() {
            val outsiderError =
                assertThrows<InvalidRotation> {
                    oncall.updateRotation(
                        owner,
                        team,
                        RotationDraft(listOf(alice.userId, outsider.userId), monday),
                    )
                }
            assertEquals("INVALID_ROTATION", outsiderError.code)
            assertThrows<InvalidRotation> { oncall.updateRotation(owner, team, RotationDraft(listOf(alice.userId, alice.userId), monday)) }
        }

        @Test
        fun `an empty order clears the rotation`() {
            oncall.updateRotation(owner, team, RotationDraft(listOf(alice.userId), monday))

            oncall.updateRotation(owner, team, RotationDraft(emptyList(), monday))

            assertNull(oncall.current(alice, team))
        }

        @Test
        fun `members who left stay listed as inactive and are skipped`() {
            oncall.updateRotation(owner, team, RotationDraft(listOf(alice.userId, bob.userId), monday))
            teamAccess.removeMember(team, alice.userId)

            assertEquals(
                listOf(RotationEntry(alice.userId, "Alice", false), RotationEntry(bob.userId, "Bob", true)),
                oncall.rotation(bob, team).entries,
            )
            assertEquals(bob.userId, oncall.current(bob, team)?.userId)
        }

        @Test
        fun `only owners or the administrator change the rotation`() {
            assertThrows<NotATeamOwner> { oncall.updateRotation(alice, team, RotationDraft(listOf(alice.userId), monday)) }
            assertThrows<NotATeamMember> { oncall.rotation(outsider, team) }
            assertEquals(1, oncall.updateRotation(admin, team, RotationDraft(listOf(alice.userId), monday)).entries.size)
        }

        @Test
        fun `editing the order applies from the current shift on`() {
            // Shifts start on Mondays at 09:00 UTC from 30 November; it is Friday 4 December.
            oncall.updateRotation(owner, team, RotationDraft(listOf(alice.userId, bob.userId), monday))
            assertEquals(alice.userId, oncall.current(alice, team)?.userId)

            oncall.updateRotation(owner, team, RotationDraft(listOf(bob.userId, alice.userId), monday))

            assertEquals(bob.userId, oncall.current(alice, team)?.userId)
            assertEquals(Source.ROTATION, oncall.current(alice, team)?.source)
        }
    }

    @Nested
    inner class Overrides {
        @Test
        fun `the owner creates an override and members list the upcoming ones by start`() {
            val later = oncall.createOverride(owner, team, OverrideDraft(bob.userId, i("2026-12-20T00:00:00Z"), i("2026-12-21T00:00:00Z")))
            val sooner =
                oncall.createOverride(
                    owner,
                    team,
                    OverrideDraft(alice.userId, i("2026-12-05T00:00:00Z"), i("2026-12-06T00:00:00Z")),
                )

            assertEquals("Bob", later.fullName)
            assertEquals(team, later.override.teamId)
            assertEquals(owner.userId, later.override.createdBy)
            assertEquals(now, later.override.createdAt)
            assertEquals(listOf(sooner.override.id, later.override.id), oncall.overrides(carol, team).map { it.override.id })
        }

        @Test
        fun `past overrides are not listed but current ones are`() {
            val current =
                oncall.createOverride(
                    owner,
                    team,
                    OverrideDraft(alice.userId, i("2026-12-04T00:00:00Z"), i("2026-12-05T00:00:00Z")),
                )
            now = i("2026-12-04T23:59:59Z")
            assertEquals(listOf(current.override.id), oncall.overrides(alice, team).map { it.override.id })

            now = i("2026-12-05T00:00:00Z")
            assertEquals(emptyList<OverrideView>(), oncall.overrides(alice, team))
        }

        @Test
        fun `rejects invalid overrides`() {
            listOf(
                OverrideDraft(outsider.userId, i("2026-12-05T00:00:00Z"), i("2026-12-06T00:00:00Z")),
                OverrideDraft(alice.userId, i("2026-12-06T00:00:00Z"), i("2026-12-06T00:00:00Z")),
                OverrideDraft(alice.userId, i("2026-12-06T00:00:00Z"), i("2026-12-05T00:00:00Z")),
                OverrideDraft(alice.userId, i("2026-12-01T00:00:00Z"), i("2026-12-04T10:00:00Z")),
                OverrideDraft(alice.userId, i("2026-12-05T00:00:00Z"), i("2027-03-05T00:00:01Z")),
            ).forEach { draft ->
                val error = assertThrows<InvalidOverride> { oncall.createOverride(owner, team, draft) }
                assertEquals("INVALID_OVERRIDE", error.code)
            }
        }

        @Test
        fun `the owner deletes an override`() {
            val created =
                oncall.createOverride(
                    owner,
                    team,
                    OverrideDraft(bob.userId, i("2026-12-05T00:00:00Z"), i("2026-12-06T00:00:00Z")),
                )

            oncall.deleteOverride(owner, team, created.override.id)

            assertEquals(emptyList<OverrideView>(), oncall.overrides(alice, team))
            val error = assertThrows<OverrideNotFound> { oncall.deleteOverride(owner, team, created.override.id) }
            assertEquals("ONCALL_OVERRIDE_NOT_FOUND", error.code)
        }

        @Test
        fun `an override of another team is not found`() {
            val created =
                oncall.createOverride(
                    owner,
                    team,
                    OverrideDraft(bob.userId, i("2026-12-05T00:00:00Z"), i("2026-12-06T00:00:00Z")),
                )

            assertThrows<OverrideNotFound> { oncall.deleteOverride(outsider, otherTeam, created.override.id) }
        }

        @Test
        fun `only owners or the administrator create or delete overrides`() {
            val draft = OverrideDraft(bob.userId, i("2026-12-05T00:00:00Z"), i("2026-12-06T00:00:00Z"))
            val created = oncall.createOverride(admin, team, draft)

            assertThrows<NotATeamOwner> { oncall.createOverride(alice, team, draft) }
            assertThrows<NotATeamOwner> { oncall.deleteOverride(alice, team, created.override.id) }
            assertThrows<NotATeamMember> { oncall.overrides(outsider, team) }
        }
    }

    @Nested
    inner class ShiftsAndCurrentResponder {
        @Test
        fun `lists named shifts in the team timezone`() {
            oncall.updateSettings(owner, team, SettingsDraft("Europe/Berlin", DayOfWeek.MONDAY, "09:00", 10))
            oncall.updateRotation(owner, team, RotationDraft(listOf(alice.userId, bob.userId), monday))

            val shifts = oncall.shifts(carol, team, i("2026-12-01T00:00:00Z"), i("2026-12-10T00:00:00Z"))

            assertEquals(
                listOf(
                    ShiftView(alice.userId, "Alice", i("2026-11-30T08:00:00Z"), i("2026-12-07T08:00:00Z"), Source.ROTATION, null),
                    ShiftView(bob.userId, "Bob", i("2026-12-07T08:00:00Z"), i("2026-12-14T08:00:00Z"), Source.ROTATION, null),
                ),
                shifts,
            )
        }

        @Test
        fun `overrides split the shifts, the latest created winning`() {
            oncall.updateRotation(owner, team, RotationDraft(listOf(alice.userId), monday))
            val vacation =
                oncall.createOverride(
                    owner,
                    team,
                    OverrideDraft(bob.userId, i("2026-12-05T00:00:00Z"), i("2026-12-08T00:00:00Z")),
                )
            now = now.plusSeconds(1)
            val swap = oncall.createOverride(owner, team, OverrideDraft(carol.userId, i("2026-12-06T00:00:00Z"), i("2026-12-07T00:00:00Z")))

            val shifts = oncall.shifts(alice, team, i("2026-12-05T00:00:00Z"), i("2026-12-08T00:00:00Z"))

            assertEquals(
                listOf(
                    ShiftView(
                        bob.userId,
                        "Bob",
                        i("2026-12-05T00:00:00Z"),
                        i("2026-12-06T00:00:00Z"),
                        Source.OVERRIDE,
                        vacation.override.id,
                    ),
                    ShiftView(
                        carol.userId,
                        "Carol",
                        i("2026-12-06T00:00:00Z"),
                        i("2026-12-07T00:00:00Z"),
                        Source.OVERRIDE,
                        swap.override.id,
                    ),
                    ShiftView(
                        bob.userId,
                        "Bob",
                        i("2026-12-07T00:00:00Z"),
                        i("2026-12-08T00:00:00Z"),
                        Source.OVERRIDE,
                        vacation.override.id,
                    ),
                ),
                shifts,
            )
        }

        @Test
        fun `a shift touching the range keeps the override boundaries even when the override started long before`() {
            oncall.updateRotation(owner, team, RotationDraft(listOf(alice.userId), monday))
            val vacation =
                oncall.createOverride(
                    owner,
                    team,
                    OverrideDraft(bob.userId, i("2026-12-04T00:00:00Z"), i("2027-02-20T00:00:00Z")),
                )

            val shifts = oncall.shifts(alice, team, i("2027-02-10T00:00:00Z"), i("2027-02-11T00:00:00Z"))

            assertEquals(
                listOf(
                    ShiftView(
                        bob.userId,
                        "Bob",
                        i("2026-12-04T00:00:00Z"),
                        i("2027-02-20T00:00:00Z"),
                        Source.OVERRIDE,
                        vacation.override.id,
                    ),
                ),
                shifts,
            )
        }

        @Test
        fun `the shift range must be forwards and at most 90 days`() {
            assertEquals(emptyList<ShiftView>(), oncall.shifts(alice, team, i("2026-12-01T00:00:00Z"), i("2027-03-01T00:00:00Z")))

            listOf(
                i("2026-12-01T00:00:00Z") to i("2027-03-01T00:00:01Z"),
                i("2026-12-01T00:00:00Z") to i("2026-12-01T00:00:00Z"),
                i("2026-12-02T00:00:00Z") to i("2026-12-01T00:00:00Z"),
            ).forEach { (from, to) ->
                val error = assertThrows<InvalidShiftRange> { oncall.shifts(alice, team, from, to) }
                assertEquals("INVALID_SHIFT_RANGE", error.code)
            }
        }

        @Test
        fun `members read shifts and the current responder, others do not`() {
            assertThrows<NotATeamMember> { oncall.shifts(outsider, team, i("2026-12-01T00:00:00Z"), i("2026-12-02T00:00:00Z")) }
            assertThrows<NotATeamMember> { oncall.current(outsider, team) }
            assertNull(oncall.current(admin, team))
        }

        @Test
        fun `the current responder comes from an override first, then the rotation`() {
            oncall.updateRotation(owner, team, RotationDraft(listOf(alice.userId, bob.userId), monday))
            val swap = oncall.createOverride(owner, team, OverrideDraft(carol.userId, i("2026-12-04T09:00:00Z"), i("2026-12-04T18:00:00Z")))

            assertEquals(
                OnCallAssignment(carol.userId, i("2026-12-04T09:00:00Z"), i("2026-12-04T18:00:00Z"), Source.OVERRIDE),
                oncall.currentResponder(team, now),
            )
            assertEquals(
                ShiftView(carol.userId, "Carol", i("2026-12-04T09:00:00Z"), i("2026-12-04T18:00:00Z"), Source.OVERRIDE, swap.override.id),
                oncall.current(alice, team),
            )
            assertEquals(
                OnCallAssignment(alice.userId, i("2026-12-04T18:00:00Z"), i("2026-12-07T09:00:00Z"), Source.ROTATION),
                oncall.currentResponder(team, i("2026-12-04T18:00:00Z")),
            )
            assertEquals(bob.userId, oncall.currentResponder(team, i("2026-12-07T09:00:00Z"))?.userId)
        }

        @Test
        fun `nobody is on call without a rotation, when everyone left, or for an unknown team`() {
            assertNull(oncall.currentResponder(team, now))

            oncall.updateRotation(owner, team, RotationDraft(listOf(alice.userId), monday))
            teamAccess.removeMember(team, alice.userId)

            assertNull(oncall.currentResponder(team, now))
            assertNull(oncall.currentResponder(UUID.randomUUID(), now))
            assertEquals(TeamOnCallSettings.DEFAULT, oncall.settings(UUID.randomUUID()))
        }

        @Test
        fun `a responder deactivated by the administrator is skipped`() {
            oncall.updateRotation(owner, team, RotationDraft(listOf(alice.userId, bob.userId), monday))

            users.deactivate(alice.userId, now)

            assertEquals(bob.userId, oncall.currentResponder(team, now)?.userId)
        }
    }
}
