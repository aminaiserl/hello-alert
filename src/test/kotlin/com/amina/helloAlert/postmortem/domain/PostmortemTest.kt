package com.amina.helloAlert.postmortem.domain

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.time.Instant
import java.util.UUID

class PostmortemTest {
    private val t0 = Instant.parse("2026-12-04T10:00:00Z")
    private val t1 = t0.plusSeconds(60)
    private val owner = UUID.randomUUID()
    private val rita = UUID.randomUUID()
    private val sam = UUID.randomUUID()

    private val fresh = Postmortem.new(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), "INC-1: Checkout down", t0)

    private val twoPerson = ApprovalPolicy(ownerId = owner, responderIds = setOf(rita, sam), soleApproverReason = null)

    @Test
    fun `a new draft has every section empty, written by AI, at version 1`() {
        assertEquals(SectionKey.entries, fresh.sections.map { it.key })
        assertEquals(setOf(SectionSource.AI), fresh.sections.map { it.source }.toSet())
        assertEquals(setOf(""), fresh.sections.map { it.content }.toSet())
        assertEquals(1, fresh.version)
        assertEquals(PostmortemStatus.DRAFT, fresh.status)
    }

    @Nested
    inner class Editing {
        @Test
        fun `an edit marks the section human, bumps the version and clears approvals`() {
            val approved = fresh.approve(rita, 1, twoPerson, t0)

            val edited = approved.edit(SectionKey.ROOT_CAUSE, "  Expired certificate  ", emptyList(), 1, t1)

            val section = edited.section(SectionKey.ROOT_CAUSE)
            assertEquals("Expired certificate", section.content)
            assertEquals(SectionSource.HUMAN, section.source)
            assertEquals(t1, section.updatedAt)
            assertEquals(2, edited.version)
            assertEquals(emptyList<Approval>(), edited.approvals)
        }

        @Test
        fun `follow-ups are a list of items with optional owners`() {
            val items = listOf(FollowUpItem("Rotate certs automatically", rita), FollowUpItem("  ", null), FollowUpItem("Add alert", null))

            val edited = fresh.edit(SectionKey.FOLLOW_UPS, "", items, 1, t1)

            assertEquals(
                listOf(FollowUpItem("Rotate certs automatically", rita), FollowUpItem("Add alert", null)),
                edited.section(SectionKey.FOLLOW_UPS).items,
            )
        }

        @Test
        fun `a stale write to a section that changed since the caller's version is a conflict`() {
            val v2 = fresh.edit(SectionKey.SUMMARY, "First", emptyList(), 1, t1)

            assertThrows<PostmortemVersionConflict> { v2.edit(SectionKey.SUMMARY, "Second", emptyList(), 1, t1) }
            assertThrows<PostmortemVersionConflict> { v2.edit(SectionKey.SUMMARY, "Future", emptyList(), 7, t1) }
        }

        @Test
        fun `a write based on an older version is accepted when its section has not changed since`() {
            val v2 = fresh.edit(SectionKey.SUMMARY, "First", emptyList(), 1, t1)

            val v3 = v2.edit(SectionKey.ROOT_CAUSE, "Cause", emptyList(), 1, t1)

            assertEquals(3, v3.version)
            assertEquals("First", v3.section(SectionKey.SUMMARY).content)
        }

        @Test
        fun `rejects oversized content`() {
            assertThrows<InvalidPostmortemEdit> {
                fresh.edit(SectionKey.SUMMARY, "x".repeat(Postmortem.MAX_SECTION_LENGTH + 1), emptyList(), 1, t1)
            }
            assertThrows<InvalidPostmortemEdit> {
                fresh.edit(SectionKey.FOLLOW_UPS, "", List(Postmortem.MAX_FOLLOW_UPS + 1) { FollowUpItem("x", null) }, 1, t1)
            }
        }

        @Test
        fun `an approved postmortem is locked`() {
            val approved = fresh.approve(rita, 1, twoPerson, t0).approve(owner, 1, twoPerson, t1)

            assertThrows<PostmortemLocked> { approved.edit(SectionKey.SUMMARY, "Late", emptyList(), 1, t1) }
        }
    }

    @Nested
    inner class Generating {
        private val generated =
            mapOf(
                SectionKey.SUMMARY to SectionContent("AI summary"),
                SectionKey.ROOT_CAUSE to SectionContent("AI cause"),
                SectionKey.FOLLOW_UPS to SectionContent("", listOf(FollowUpItem("Add a check", null))),
            )

        @Test
        fun `overwrites only sections still written by AI`() {
            val edited = fresh.edit(SectionKey.ROOT_CAUSE, "Human cause", emptyList(), 1, t0)

            val regenerated = edited.applyGenerated(generated, t1)

            assertEquals("AI summary", regenerated.section(SectionKey.SUMMARY).content)
            assertEquals(SectionSource.AI, regenerated.section(SectionKey.SUMMARY).source)
            assertEquals("Human cause", regenerated.section(SectionKey.ROOT_CAUSE).content)
            assertEquals(listOf(FollowUpItem("Add a check", null)), regenerated.section(SectionKey.FOLLOW_UPS).items)
            assertEquals(3, regenerated.version)
        }

        @Test
        fun `changing content clears approvals, identical content changes nothing`() {
            val once = fresh.applyGenerated(generated, t0)
            val approved = once.approve(rita, once.version, twoPerson, t0)

            assertSame(approved, approved.applyGenerated(generated, t1))
            assertEquals(emptyList<Approval>(), approved.applyGenerated(mapOf(SectionKey.SUMMARY to SectionContent("New")), t1).approvals)
        }

        @Test
        fun `an approved postmortem is never regenerated`() {
            val approved = fresh.approve(rita, 1, twoPerson, t0).approve(owner, 1, twoPerson, t1)

            assertSame(approved, approved.applyGenerated(generated, t1))
        }
    }

    @Nested
    inner class Approving {
        @Test
        fun `an incident responder, then the owner, approve it`() {
            val first = fresh.approve(rita, 1, twoPerson, t0)
            assertEquals(PostmortemStatus.DRAFT, first.status)
            assertEquals(listOf(Approval(rita, ApprovalStep.RESPONDER, 1, t0)), first.approvals)

            val second = first.approve(owner, 1, twoPerson, t1)

            assertEquals(PostmortemStatus.APPROVED, second.status)
            assertEquals(t1, second.approvedAt)
            assertEquals(listOf(ApprovalStep.RESPONDER, ApprovalStep.OWNER), second.approvals.map { it.step })
            assertNull(second.soleApproverReason)
        }

        @Test
        fun `the owner cannot go first when a responder approval is required`() {
            assertThrows<ResponderApprovalRequired> { fresh.approve(owner, 1, twoPerson, t0) }
        }

        @Test
        fun `someone who is neither an incident responder nor the owner cannot approve`() {
            assertThrows<NotAnIncidentResponder> { fresh.approve(UUID.randomUUID(), 1, twoPerson, t0) }
        }

        @Test
        fun `after the responder step only the owner may approve`() {
            val first = fresh.approve(rita, 1, twoPerson, t0)

            assertThrows<OwnerApprovalRequired> { first.approve(sam, 1, twoPerson, t1) }
        }

        @Test
        fun `the same person cannot approve twice`() {
            val first = fresh.approve(rita, 1, twoPerson, t0)
            // Rita became the owner in the meantime: still not a second, distinct person.
            val ritaOwns = ApprovalPolicy(ownerId = rita, responderIds = setOf(sam), soleApproverReason = null)

            assertThrows<DuplicateApprover> { first.approve(rita, 1, twoPerson, t1) }
            assertThrows<DuplicateApprover> { first.approve(rita, 1, ritaOwns, t1) }
        }

        @Test
        fun `an approval is bound to the current version`() {
            val edited = fresh.edit(SectionKey.SUMMARY, "Changed", emptyList(), 1, t0)

            assertThrows<PostmortemVersionConflict> { edited.approve(rita, 1, twoPerson, t1) }
        }

        @Test
        fun `an approved postmortem cannot be approved again`() {
            val approved = fresh.approve(rita, 1, twoPerson, t0).approve(owner, 1, twoPerson, t1)

            assertThrows<PostmortemAlreadyApproved> { approved.approve(sam, 1, twoPerson, t1) }
        }

        @Test
        fun `the owner's approval alone finalizes it when the rule allows a single approver`() {
            val sole =
                ApprovalPolicy(ownerId = owner, responderIds = emptySet(), soleApproverReason = SoleApproverReason.COMMANDER_IS_OWNER)

            assertThrows<OwnerApprovalRequired> { fresh.approve(rita, 1, sole, t0) }
            val approved = fresh.approve(owner, 1, sole, t0)

            assertEquals(PostmortemStatus.APPROVED, approved.status)
            assertEquals(listOf(Approval(owner, ApprovalStep.OWNER, 1, t0)), approved.approvals)
            assertEquals(SoleApproverReason.COMMANDER_IS_OWNER, approved.soleApproverReason)
        }

        @Test
        fun `the next step follows the policy and collected approvals`() {
            val sole = ApprovalPolicy(ownerId = owner, responderIds = emptySet(), soleApproverReason = SoleApproverReason.NO_OTHER_MEMBER)

            assertEquals(ApprovalStep.RESPONDER, fresh.nextStep(twoPerson))
            assertEquals(ApprovalStep.OWNER, fresh.approve(rita, 1, twoPerson, t0).nextStep(twoPerson))
            assertEquals(ApprovalStep.OWNER, fresh.nextStep(sole))
            assertNull(fresh.approve(owner, 1, sole, t0).nextStep(sole))
        }
    }
}
