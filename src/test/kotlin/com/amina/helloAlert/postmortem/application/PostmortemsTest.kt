package com.amina.helloAlert.postmortem.application

import com.amina.helloAlert.identity.application.NotATeamMember
import com.amina.helloAlert.identity.application.TeamRole
import com.amina.helloAlert.incidents.application.IncidentNotFound
import com.amina.helloAlert.incidents.application.NewTimelineEntry
import com.amina.helloAlert.knowledge.application.SourceType
import com.amina.helloAlert.postmortem.domain.ApprovalStep
import com.amina.helloAlert.postmortem.domain.FollowUpItem
import com.amina.helloAlert.postmortem.domain.InvalidPostmortemEdit
import com.amina.helloAlert.postmortem.domain.NotAnIncidentResponder
import com.amina.helloAlert.postmortem.domain.PostmortemLocked
import com.amina.helloAlert.postmortem.domain.PostmortemStatus
import com.amina.helloAlert.postmortem.domain.PostmortemVersionConflict
import com.amina.helloAlert.postmortem.domain.ResponderApprovalRequired
import com.amina.helloAlert.postmortem.domain.SectionContent
import com.amina.helloAlert.postmortem.domain.SectionKey
import com.amina.helloAlert.postmortem.domain.SectionSource
import com.amina.helloAlert.postmortem.domain.SoleApproverReason
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.time.Instant
import java.util.UUID

class PostmortemsTest {
    private val kit = PostmortemTestKit()
    private val team = kit.team()
    private val otherTeam = kit.team("Search")
    private val owner = kit.member(team, "Olive Owner", TeamRole.OWNER)
    private val rita = kit.member(team, "Rita Responder")
    private val sam = kit.member(team, "Sam Silent")
    private val outsider = kit.member(otherTeam, "Oscar Outsider", TeamRole.OWNER)
    private val incident = kit.incident(team, commander = rita)

    private fun version() = kit.store.forIncident(incident.id)!!.version

    @Nested
    inner class Reading {
        @Test
        fun `the draft is created lazily on first read`() {
            val details = kit.postmortems.draft(rita, incident.id)

            assertEquals(incident.id, details.postmortem.incidentId)
            assertEquals(PostmortemStatus.DRAFT, details.postmortem.status)
            assertEquals(details.postmortem, kit.postmortems.draft(owner, incident.id).postmortem)
        }

        @Test
        fun `only team members and the administrator read it`() {
            assertThrows<NotATeamMember> { kit.postmortems.draft(outsider, incident.id) }
            assertThrows<IncidentNotFound> { kit.postmortems.draft(rita, UUID.randomUUID()) }
            kit.postmortems.draft(kit.admin, incident.id)
        }

        @Test
        fun `details tell who still needs to approve and whether the caller can`() {
            val forRita = kit.postmortems.draft(rita, incident.id)
            val forOwner = kit.postmortems.draft(owner, incident.id)

            assertEquals(ApprovalStep.RESPONDER, forRita.nextStep)
            assertEquals(setOf(rita.userId), forRita.policy.responderIds)
            assertEquals(owner.userId, forRita.policy.ownerId)
            assertTrue(forRita.canApprove)
            assertFalse(forOwner.canApprove)
            assertEquals("Olive Owner", forRita.people[owner.userId])
            assertEquals("Rita Responder", forRita.people[rita.userId])
        }

        @Test
        fun `lists postmortems of the caller's teams with a status filter, the administrator sees all`() {
            val elsewhere = kit.incident(otherTeam, commander = outsider)
            kit.postmortems.draft(rita, incident.id)
            kit.postmortems.draft(outsider, elsewhere.id)
            kit.postmortems.approve(outsider, elsewhere.id, 1)

            assertEquals(listOf(incident.id), kit.postmortems.list(rita, PostmortemQuery()).map { it.incidentId })
            assertEquals(listOf(elsewhere.id), kit.postmortems.list(outsider, PostmortemQuery()).map { it.incidentId })
            assertEquals(
                listOf(elsewhere.id),
                kit.postmortems.list(kit.admin, PostmortemQuery(status = PostmortemStatus.APPROVED)).map { it.incidentId },
            )
            assertEquals(2, kit.postmortems.list(kit.admin, PostmortemQuery()).size)
            assertEquals(emptyList<Any>(), kit.postmortems.list(rita, PostmortemQuery(teamId = otherTeam)))
        }
    }

    @Nested
    inner class Editing {
        @Test
        fun `members edit sections, which become human-written`() {
            kit.postmortems.draft(rita, incident.id)

            val details = kit.postmortems.editSection(sam, incident.id, SectionKey.CUSTOMER_IMPACT, SectionContent("No payments"), 1)

            val section = details.postmortem.section(SectionKey.CUSTOMER_IMPACT)
            assertEquals("No payments", section.content)
            assertEquals(SectionSource.HUMAN, section.source)
            assertEquals(2, details.postmortem.version)
            assertThrows<NotATeamMember> {
                kit.postmortems.editSection(outsider, incident.id, SectionKey.SUMMARY, SectionContent("x"), 2)
            }
        }

        @Test
        fun `a stale write is a conflict`() {
            kit.postmortems.editSection(sam, incident.id, SectionKey.SUMMARY, SectionContent("One"), 1)

            assertThrows<PostmortemVersionConflict> {
                kit.postmortems.editSection(rita, incident.id, SectionKey.SUMMARY, SectionContent("Two"), 1)
            }
        }

        @Test
        fun `follow-up owners must be members of the team`() {
            val items = listOf(FollowUpItem("Add canary", rita.userId))
            val details = kit.postmortems.editSection(rita, incident.id, SectionKey.FOLLOW_UPS, SectionContent("", items), 1)
            assertEquals(items, details.postmortem.section(SectionKey.FOLLOW_UPS).items)

            assertThrows<InvalidPostmortemEdit> {
                kit.postmortems.editSection(
                    rita,
                    incident.id,
                    SectionKey.FOLLOW_UPS,
                    SectionContent("", listOf(FollowUpItem("x", outsider.userId))),
                    2,
                )
            }
        }

        @Test
        fun `an edit after an approval clears the collected approvals`() {
            kit.postmortems.approve(rita, incident.id, 1)

            val details = kit.postmortems.editSection(sam, incident.id, SectionKey.SUMMARY, SectionContent("Changed"), 1)

            assertEquals(emptyList<Any>(), details.postmortem.approvals)
            assertEquals(ApprovalStep.RESPONDER, details.nextStep)
        }
    }

    @Nested
    inner class Approving {
        @Test
        fun `an incident responder then the owner approve it, which locks, records and indexes it`() {
            kit.postmortems.editSection(rita, incident.id, SectionKey.ROOT_CAUSE, SectionContent("Expired certificate"), 1)
            kit.postmortems.approve(rita, incident.id, 2)
            kit.now = Instant.parse("2026-12-04T13:00:00Z")

            val details = kit.postmortems.approve(owner, incident.id, 2)

            val approved = details.postmortem
            assertEquals(PostmortemStatus.APPROVED, approved.status)
            assertEquals(listOf(rita.userId, owner.userId), approved.approvals.map { it.userId })
            assertNull(details.nextStep)
            val entry = kit.incidents.list(incident.id).last()
            assertEquals("POSTMORTEM_APPROVED", entry.type)
            assertEquals(owner.userId, entry.actorId)
            assertEquals(approved.id.toString(), entry.details["postmortemId"])
            assertEquals(listOf(rita.userId.toString(), owner.userId.toString()), entry.details["approverIds"])
            assertEquals(null, entry.details["singleApproverReason"])
            val indexed = kit.indexer.indexed.single()
            assertEquals(SourceType.POSTMORTEM, indexed.sourceType)
            assertEquals(approved.id, indexed.sourceId)
            assertEquals(team, indexed.teamId)
            assertEquals("INC-1: Checkout is down", indexed.title)
            assertEquals(incident.serviceIds, indexed.serviceIds)
            assertTrue(indexed.markdown.contains("## Root cause\n\nExpired certificate"))
            assertThrows<PostmortemLocked> {
                kit.postmortems.editSection(rita, incident.id, SectionKey.SUMMARY, SectionContent("Late"), 2)
            }
        }

        @Test
        fun `incident responders are team members other than the owner who acted on the incident`() {
            assertThrows<NotAnIncidentResponder> { kit.postmortems.approve(sam, incident.id, 1) }

            kit.incidents.append(incident.id, NewTimelineEntry("NOTE", sam.userId, "Checked the logs", occurredAt = kit.now))

            assertEquals(
                ApprovalStep.RESPONDER,
                kit.postmortems
                    .approve(sam, incident.id, version())
                    .postmortem.approvals
                    .single()
                    .step,
            )
        }

        @Test
        fun `the owner cannot give the first approval when a responder approval is needed`() {
            assertThrows<ResponderApprovalRequired> { kit.postmortems.approve(owner, incident.id, 1) }
        }

        @Test
        fun `the owner's approval alone finalizes it when the owner is the incident commander`() {
            val ownCommand = kit.incident(team, commander = owner)

            val details = kit.postmortems.approve(owner, ownCommand.id, 1)

            assertEquals(PostmortemStatus.APPROVED, details.postmortem.status)
            assertEquals(SoleApproverReason.COMMANDER_IS_OWNER, details.postmortem.soleApproverReason)
            assertEquals(
                "COMMANDER_IS_OWNER",
                kit.incidents
                    .list(ownCommand.id)
                    .last()
                    .details["singleApproverReason"],
            )
        }

        @Test
        fun `the owner's approval alone finalizes it when the team has no other member`() {
            val soloTeam = kit.team("Solo")
            val soloOwner = kit.member(soloTeam, "Solo Owner", TeamRole.OWNER)
            val soloIncident = kit.incident(soloTeam, commander = null)

            val details = kit.postmortems.approve(soloOwner, soloIncident.id, 1)

            assertEquals(SoleApproverReason.NO_OTHER_MEMBER, details.postmortem.soleApproverReason)
        }

        @Test
        fun `an approval of an old version is a conflict`() {
            kit.postmortems.editSection(sam, incident.id, SectionKey.SUMMARY, SectionContent("Changed"), 1)

            assertThrows<PostmortemVersionConflict> { kit.postmortems.approve(rita, incident.id, 1) }
        }
    }

    @Test
    fun `exports the postmortem as Markdown`() {
        kit.postmortems.editSection(rita, incident.id, SectionKey.SUMMARY, SectionContent("Checkout failed."), 1)
        kit.postmortems.editSection(
            rita,
            incident.id,
            SectionKey.FOLLOW_UPS,
            SectionContent("", listOf(FollowUpItem("Add canary", rita.userId), FollowUpItem("Write test", null))),
            2,
        )

        val markdown = kit.postmortems.markdown(sam, incident.id)

        assertTrue(markdown.startsWith("# INC-1: Checkout is down\n"), markdown)
        assertTrue(markdown.contains("## Summary\n\nCheckout failed.\n"), markdown)
        assertTrue(markdown.contains("## Customer impact\n\n_Not written yet._\n"), markdown)
        assertTrue(markdown.contains("- [ ] Add canary (owner: Rita Responder)\n- [ ] Write test\n"), markdown)
        assertThrows<NotATeamMember> { kit.postmortems.markdown(outsider, incident.id) }
    }
}
