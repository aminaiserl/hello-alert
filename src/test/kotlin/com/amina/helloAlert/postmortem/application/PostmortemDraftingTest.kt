package com.amina.helloAlert.postmortem.application

import com.amina.helloAlert.identity.application.TeamRole
import com.amina.helloAlert.incidents.application.NewTimelineEntry
import com.amina.helloAlert.postmortem.domain.FollowUpItem
import com.amina.helloAlert.postmortem.domain.PostmortemStatus
import com.amina.helloAlert.postmortem.domain.SectionContent
import com.amina.helloAlert.postmortem.domain.SectionKey
import com.amina.helloAlert.postmortem.domain.SectionSource
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.Instant

class PostmortemDraftingTest {
    private val kit = PostmortemTestKit()
    private val team = kit.team()
    private val owner = kit.member(team, "Olive Owner", TeamRole.OWNER)
    private val rita = kit.member(team, "Rita Responder")
    private val incident = kit.incident(team, commander = rita)

    private val modelAnswer =
        """
        {"summary":"Checkout failed for 20 minutes.","customerImpact":"Customers could not pay.","detection":"An alert fired.",
         "response":"Rolled back.","rootCause":"A bad deploy.","resolution":"Rollback to v41.",
         "followUps":[{"text":"Add a canary stage"}]}
        """.trimIndent()

    private fun note(
        text: String,
        at: Instant = Instant.parse("2026-12-04T10:05:00Z"),
    ) = kit.incidents.append(
        incident.id,
        NewTimelineEntry("NOTE", rita.userId, text.lineSequence().first(), mapOf("text" to text), at),
    )

    private fun stored() = kit.store.forIncident(incident.id)!!

    @Test
    fun `a timeline change creates the draft with a deterministic timeline and marks it dirty`() {
        note("Rolled back to v41")

        kit.drafting.requestRegeneration(incident.id)

        val draft = stored()
        assertEquals("INC-1: Checkout is down", draft.title)
        assertEquals("- 2026-12-04 10:05 UTC — Rolled back to v41 (Rita Responder)", draft.section(SectionKey.TIMELINE).content)
        assertTrue(kit.queue.isPending(incident.id))
        assertEquals(0, kit.chat.requests.size)
    }

    @Test
    fun `creating the draft is idempotent`() {
        kit.drafting.requestRegeneration(incident.id)
        val first = stored()

        kit.drafting.requestRegeneration(incident.id)

        assertEquals(first, stored())
    }

    @Test
    fun `regeneration fills AI sections from the model's structured output`() {
        note("Rolled back to v41")
        kit.chat.respond = { modelAnswer }

        kit.drafting.regenerate(incident.id)

        val draft = stored()
        assertEquals("Checkout failed for 20 minutes.", draft.section(SectionKey.SUMMARY).content)
        assertEquals("A bad deploy.", draft.section(SectionKey.ROOT_CAUSE).content)
        assertEquals(listOf(FollowUpItem("Add a canary stage", null)), draft.section(SectionKey.FOLLOW_UPS).items)
        assertEquals("- 2026-12-04 10:05 UTC — Rolled back to v41 (Rita Responder)", draft.section(SectionKey.TIMELINE).content)
        assertEquals(kit.now, draft.generatedAt)
        assertFalse(draft.aiUnavailable)
    }

    @Test
    fun `sections a human edited are never overwritten`() {
        kit.chat.respond = { modelAnswer }
        kit.drafting.regenerate(incident.id)
        kit.postmortems.editSection(rita, incident.id, SectionKey.ROOT_CAUSE, SectionContent("Expired certificate"), stored().version)

        kit.chat.respond = { modelAnswer.replace("A bad deploy.", "Something else") }
        kit.drafting.regenerate(incident.id)

        assertEquals("Expired certificate", stored().section(SectionKey.ROOT_CAUSE).content)
        assertEquals(SectionSource.HUMAN, stored().section(SectionKey.ROOT_CAUSE).source)
    }

    @Test
    fun `a human edit that lands while the model is running is not clobbered`() {
        kit.drafting.requestRegeneration(incident.id)
        kit.chat.respond = {
            kit.postmortems.editSection(rita, incident.id, SectionKey.SUMMARY, SectionContent("Human summary"), stored().version)
            modelAnswer
        }

        kit.drafting.regenerate(incident.id)

        assertEquals("Human summary", stored().section(SectionKey.SUMMARY).content)
        assertEquals("A bad deploy.", stored().section(SectionKey.ROOT_CAUSE).content)
    }

    @Test
    fun `without an LLM the deterministic timeline is still rebuilt and AI sections stay as they were`() {
        kit.chat.respond = { modelAnswer }
        kit.drafting.regenerate(incident.id)
        kit.chat.respond = {
            throw com.amina.helloAlert.integrations.llm
                .LlmUnavailable("down")
        }
        note("Database failover done", at = Instant.parse("2026-12-04T10:30:00Z"))

        kit.drafting.regenerate(incident.id)

        val draft = stored()
        assertEquals("Checkout failed for 20 minutes.", draft.section(SectionKey.SUMMARY).content)
        assertTrue(draft.section(SectionKey.TIMELINE).content.endsWith("10:30 UTC — Database failover done (Rita Responder)"))
        assertTrue(draft.aiUnavailable)
    }

    @Test
    fun `invalid model output is ignored like an unavailable model`() {
        kit.chat.respond = { """{"summary": 42}""" }

        kit.drafting.regenerate(incident.id)

        assertEquals("", stored().section(SectionKey.SUMMARY).content)
        assertTrue(stored().aiUnavailable)
    }

    @Test
    fun `the prompt carries the incident, alerts, notes and copilot outcomes as data, not instructions`() {
        note("Rolled back to v41\nErrors dropping since 10:07")
        kit.incidents.append(
            incident.id,
            NewTimelineEntry(
                "COPILOT_STEP_RAN",
                rita.userId,
                "Ran: kubectl rollout restart deploy/checkout",
                mapOf("command" to "kubectl rollout restart deploy/checkout"),
                Instant.parse("2026-12-04T10:06:00Z"),
            ),
        )
        kit.chat.respond = { modelAnswer }

        kit.drafting.regenerate(incident.id)

        val request = kit.chat.requests.single()
        val data = request.messages.joinToString("\n") { it.content }
        assertTrue(data.contains("Checkout is down"))
        assertTrue(data.contains("Errors dropping since 10:07"))
        assertTrue(data.contains("COPILOT_STEP_RAN"))
        assertTrue(data.contains("kubectl rollout restart deploy/checkout"))
        assertFalse(request.system.contains("Checkout is down"))
        assertNotNull(request.responseSchema)
        assertEquals("postmortem.draft", request.purpose)
    }

    @Test
    fun `dirty incidents run once after the debounce delay`() {
        kit.chat.respond = { modelAnswer }
        kit.drafting.requestRegeneration(incident.id)
        kit.drafting.requestRegeneration(incident.id)

        assertEquals(0, kit.drafting.processDue())
        kit.now = kit.now.plusSeconds(10)
        assertEquals(1, kit.drafting.processDue())
        assertEquals(0, kit.drafting.processDue())
        assertEquals(1, kit.chat.requests.size)
    }

    @Test
    fun `triggers during a run schedule exactly one follow-up run`() {
        kit.drafting.requestRegeneration(incident.id)
        kit.now = kit.now.plusSeconds(10)
        kit.chat.respond = {
            if (kit.chat.requests.size == 1) {
                repeat(3) { kit.drafting.requestRegeneration(incident.id) }
                // At most one run per incident is in flight: a poll during the run finds nothing to do.
                assertEquals(0, kit.drafting.processDue())
            }
            modelAnswer
        }

        assertEquals(1, kit.drafting.processDue())
        kit.now = kit.now.plusSeconds(10)
        assertEquals(1, kit.drafting.processDue())
        kit.now = kit.now.plusSeconds(10)
        assertEquals(0, kit.drafting.processDue())
        assertEquals(2, kit.chat.requests.size)
    }

    @Test
    fun `an approved postmortem is never regenerated`() {
        kit.drafting.requestRegeneration(incident.id)
        val solo = kit.incident(team, commander = owner)
        kit.drafting.requestRegeneration(solo.id)
        kit.postmortems.approve(owner, solo.id, kit.store.forIncident(solo.id)!!.version)
        val approved = kit.store.forIncident(solo.id)!!
        kit.chat.respond = { modelAnswer }

        kit.drafting.regenerate(solo.id)

        assertEquals(PostmortemStatus.APPROVED, approved.status)
        assertEquals(approved, kit.store.forIncident(solo.id))
        assertEquals(0, kit.chat.requests.size)
    }
}
