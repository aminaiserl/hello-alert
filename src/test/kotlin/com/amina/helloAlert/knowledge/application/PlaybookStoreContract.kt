package com.amina.helloAlert.knowledge.application

import com.amina.helloAlert.knowledge.domain.Playbook
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.Instant
import java.util.UUID

/** Shared behavioural contract for every [PlaybookStore] implementation. */
abstract class PlaybookStoreContract {
    protected abstract val store: PlaybookStore

    protected abstract fun givenTeam(): UUID

    protected abstract fun givenService(teamId: UUID): UUID

    private val createdAt = Instant.parse("2026-12-01T09:00:00Z")

    @Test
    fun `stores a playbook with its service tags and reads it back`() {
        val team = givenTeam()
        val playbook = playbook(team, "Restart API", setOf(givenService(team), givenService(team)))

        store.insert(playbook)

        assertEquals(playbook, store.get(playbook.id))
        assertNull(store.get(UUID.randomUUID()))
    }

    @Test
    fun `overwrites an active playbook including its tags`() {
        val team = givenTeam()
        val original = playbook(team, "Old", setOf(givenService(team)))
        store.insert(original)
        val changed =
            original.copy(
                title = "New",
                markdown = "# New\nbody",
                serviceIds = setOf(givenService(team)),
                updatedAt = createdAt.plusSeconds(60),
            )

        assertTrue(store.update(changed))

        assertEquals(changed, store.get(original.id))
        assertFalse(store.update(playbook(team, "Ghost")))
    }

    @Test
    fun `lists a team's active playbooks by title and filters by service`() {
        val team = givenTeam()
        val tagged = givenService(team)
        val beta = playbook(team, "beta", setOf(tagged))
        val alpha = playbook(team, "Alpha")
        val archived = playbook(team, "Archived", setOf(tagged))
        listOf(beta, alpha, archived, playbook(givenTeam(), "Other team", emptySet())).forEach(store::insert)
        store.archive(archived.id, createdAt)

        assertEquals(listOf(alpha, beta), store.listForTeam(team, null))
        assertEquals(listOf(beta), store.listForTeam(team, tagged))
        assertEquals(emptyList<Playbook>(), store.listForTeam(team, UUID.randomUUID()))
    }

    @Test
    fun `archiving hides the playbook and happens once`() {
        val playbook = playbook(givenTeam(), "Gone")
        store.insert(playbook)

        assertTrue(store.archive(playbook.id, createdAt))

        assertNull(store.get(playbook.id))
        assertFalse(store.archive(playbook.id, createdAt))
        assertFalse(store.update(playbook))
    }

    private fun playbook(
        teamId: UUID,
        title: String,
        serviceIds: Set<UUID> = emptySet(),
    ) = Playbook(
        id = UUID.randomUUID(),
        teamId = teamId,
        title = title,
        markdown = "# $title\n```bash\necho <name>\n```",
        serviceIds = serviceIds,
        createdAt = createdAt,
        updatedAt = createdAt,
    )
}
