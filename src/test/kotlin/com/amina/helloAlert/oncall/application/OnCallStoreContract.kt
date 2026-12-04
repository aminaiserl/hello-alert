package com.amina.helloAlert.oncall.application

import com.amina.helloAlert.oncall.domain.Rotation
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.DayOfWeek
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.util.UUID

/** Shared behavioural contract for every [OnCallStore] implementation. */
abstract class OnCallStoreContract {
    protected abstract val store: OnCallStore

    protected abstract fun givenTeam(): UUID

    protected abstract fun givenUser(): UUID

    private val at = Instant.parse("2026-12-04T10:00:00Z")

    @Test
    fun `has no settings until they are saved, then reads them back`() {
        val team = givenTeam()
        val settings = TeamOnCallSettings(ZoneId.of("Europe/Berlin"), DayOfWeek.WEDNESDAY, LocalTime.of(14, 30), Duration.ofMinutes(25))

        assertNull(store.settings(team))
        store.saveSettings(team, settings, at)

        assertEquals(settings, store.settings(team))
    }

    @Test
    fun `saving settings again replaces them`() {
        val team = givenTeam()
        store.saveSettings(team, TeamOnCallSettings.DEFAULT, at)
        val changed = TeamOnCallSettings(ZoneId.of("America/New_York"), DayOfWeek.FRIDAY, LocalTime.of(17, 0), Duration.ofMinutes(1))

        store.saveSettings(team, changed, at.plusSeconds(60))

        assertEquals(changed, store.settings(team))
        assertNull(store.settings(givenTeam()))
    }

    @Test
    fun `stores a rotation keeping its order and replaces it on save`() {
        val team = givenTeam()
        val (a, b, c) = listOf(givenUser(), givenUser(), givenUser())

        assertNull(store.rotation(team))
        store.saveRotation(team, Rotation(listOf(c, a, b), LocalDate.parse("2026-12-07")), at)
        assertEquals(Rotation(listOf(c, a, b), LocalDate.parse("2026-12-07")), store.rotation(team))

        store.saveRotation(team, Rotation(listOf(b, c), LocalDate.parse("2026-12-14")), at.plusSeconds(60))
        assertEquals(Rotation(listOf(b, c), LocalDate.parse("2026-12-14")), store.rotation(team))

        store.saveRotation(team, Rotation(emptyList(), LocalDate.parse("2026-12-21")), at.plusSeconds(120))
        assertEquals(Rotation(emptyList(), LocalDate.parse("2026-12-21")), store.rotation(team))
        assertNull(store.rotation(givenTeam()))
    }

    @Test
    fun `finds an override by team and id`() {
        val team = givenTeam()
        val override = override(team, givenUser(), "2026-12-08T00:00:00Z", "2026-12-09T00:00:00Z")

        store.insertOverride(override)

        assertEquals(override, store.findOverride(team, override.id))
        assertNull(store.findOverride(givenTeam(), override.id))
        assertNull(store.findOverride(team, UUID.randomUUID()))
    }

    @Test
    fun `lists the overrides overlapping a range in creation order`() {
        val team = givenTeam()
        val user = givenUser()
        val later = override(team, user, "2026-12-10T00:00:00Z", "2026-12-11T00:00:00Z", createdAt = at)
        val earlier = override(team, user, "2026-12-08T00:00:00Z", "2026-12-12T00:00:00Z", createdAt = at.plusSeconds(1))
        val sameInstant = override(team, user, "2026-12-09T00:00:00Z", "2026-12-10T00:00:00Z", createdAt = at.plusSeconds(1))
        val before = override(team, user, "2026-12-01T00:00:00Z", "2026-12-08T00:00:00Z")
        val after = override(team, user, "2026-12-12T00:00:00Z", "2026-12-13T00:00:00Z")
        listOf(later, earlier, sameInstant, before, after).forEach(store::insertOverride)
        store.insertOverride(override(givenTeam(), user, "2026-12-08T00:00:00Z", "2026-12-12T00:00:00Z"))

        val listed = store.overrides(team, Instant.parse("2026-12-08T00:00:00Z"), Instant.parse("2026-12-12T00:00:00Z"))

        assertEquals(listOf(later.id, earlier.id, sameInstant.id), listed.map { it.id })
    }

    @Test
    fun `deleted overrides are hidden`() {
        val team = givenTeam()
        val override = override(team, givenUser(), "2026-12-08T00:00:00Z", "2026-12-09T00:00:00Z")
        store.insertOverride(override)

        assertFalse(store.deleteOverride(givenTeam(), override.id, at))
        assertTrue(store.deleteOverride(team, override.id, at))

        assertNull(store.findOverride(team, override.id))
        assertEquals(
            emptyList<OnCallOverride>(),
            store.overrides(team, Instant.parse("2026-12-01T00:00:00Z"), Instant.parse("2026-12-31T00:00:00Z")),
        )
        assertFalse(store.deleteOverride(team, override.id, at))
    }

    private fun override(
        teamId: UUID,
        userId: UUID,
        startsAt: String,
        endsAt: String,
        createdAt: Instant = at,
    ) = OnCallOverride(UUID.randomUUID(), teamId, userId, Instant.parse(startsAt), Instant.parse(endsAt), userId, createdAt)
}
