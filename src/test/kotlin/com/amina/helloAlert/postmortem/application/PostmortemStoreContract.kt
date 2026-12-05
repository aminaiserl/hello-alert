package com.amina.helloAlert.postmortem.application

import com.amina.helloAlert.postmortem.domain.ApprovalPolicy
import com.amina.helloAlert.postmortem.domain.FollowUpItem
import com.amina.helloAlert.postmortem.domain.Postmortem
import com.amina.helloAlert.postmortem.domain.PostmortemStatus
import com.amina.helloAlert.postmortem.domain.SectionKey
import com.amina.helloAlert.postmortem.domain.SoleApproverReason
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.Instant
import java.util.UUID

/** Shared behavioural contract for every [PostmortemStore] implementation. */
abstract class PostmortemStoreContract {
    protected abstract val store: PostmortemStore

    protected abstract fun givenTeam(): UUID

    /** An incident of [teamId]. */
    protected abstract fun givenIncident(teamId: UUID): UUID

    protected abstract fun givenUser(): UUID

    private val at = Instant.parse("2026-12-04T10:00:00Z")

    private fun draft(teamId: UUID = givenTeam()): Postmortem =
        Postmortem.new(UUID.randomUUID(), givenIncident(teamId), teamId, "INC-1: Checkout down", at)

    @Test
    fun `inserts one postmortem per incident`() {
        val draft = draft()

        assertTrue(store.insertIfAbsent(draft))
        assertFalse(store.insertIfAbsent(draft.copy(id = UUID.randomUUID(), title = "Other")))

        assertEquals(draft, store.forIncident(draft.incidentId))
        assertEquals(draft, store.get(draft.id))
        assertNull(store.forIncident(UUID.randomUUID()))
        assertNull(store.get(UUID.randomUUID()))
    }

    @Test
    fun `updates only from the expected revision and round-trips every field`() {
        val owner = givenUser()
        val draft = draft().also(store::insertIfAbsent)
        val later = at.plusSeconds(90)
        val changed =
            draft
                .edit(SectionKey.FOLLOW_UPS, "", listOf(FollowUpItem("Add alert", owner), FollowUpItem("Write test", null)), 1, later)
                .edit(SectionKey.SUMMARY, "Checkout failed for 20 minutes", emptyList(), 1, later)
                .approve(owner, 3, ApprovalPolicy(owner, emptySet(), SoleApproverReason.NO_OTHER_MEMBER), later)
                .copy(title = "INC-1: Renamed", aiUnavailable = true, generatedAt = later)
                .copy(revision = draft.revision + 1)

        assertTrue(store.update(changed, expectedRevision = draft.revision))
        assertFalse(store.update(changed.copy(title = "Lost update", revision = 1), expectedRevision = draft.revision))

        assertEquals(changed, store.get(draft.id))
        assertEquals(PostmortemStatus.APPROVED, store.get(draft.id)!!.status)
    }

    @Test
    fun `searches by teams and status, most recently updated first`() {
        val team = givenTeam()
        val other = givenTeam()
        val older = draft(team).also(store::insertIfAbsent)
        val newer = draft(team).copy(updatedAt = at.plusSeconds(60)).also(store::insertIfAbsent)
        val elsewhere = draft(other).also(store::insertIfAbsent)
        val approved =
            draft(team)
                .let { it.copy(status = PostmortemStatus.APPROVED, updatedAt = at.minusSeconds(60)) }
                .also(store::insertIfAbsent)

        assertEquals(listOf(newer, older, approved), store.search(PostmortemFilter(setOf(team)), 10))
        assertEquals(listOf(newer, older), store.search(PostmortemFilter(setOf(team), status = PostmortemStatus.DRAFT), 10))
        assertEquals(listOf(elsewhere), store.search(PostmortemFilter(setOf(team, other), teamId = other), 10))
        assertEquals(listOf(newer), store.search(PostmortemFilter(setOf(team)), 1))
        assertEquals(emptyList<Postmortem>(), store.search(PostmortemFilter(emptySet()), 10))
        assertTrue(store.search(PostmortemFilter(null), 500).containsAll(listOf(older, newer, elsewhere, approved)))
    }
}
