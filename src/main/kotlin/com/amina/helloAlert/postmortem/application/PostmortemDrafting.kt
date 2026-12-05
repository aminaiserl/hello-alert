package com.amina.helloAlert.postmortem.application

import com.amina.helloAlert.identity.application.UserDirectory
import com.amina.helloAlert.incidents.application.IncidentReader
import com.amina.helloAlert.incidents.application.IncidentTimeline
import com.amina.helloAlert.incidents.application.IncidentView
import com.amina.helloAlert.incidents.application.TimelineEntry
import com.amina.helloAlert.integrations.llm.ChatModel
import com.amina.helloAlert.integrations.llm.LlmUnavailable
import com.amina.helloAlert.postmortem.domain.Postmortem
import com.amina.helloAlert.postmortem.domain.PostmortemStatus
import com.amina.helloAlert.postmortem.domain.SectionContent
import com.amina.helloAlert.postmortem.domain.SectionKey
import org.slf4j.LoggerFactory
import java.time.Clock
import java.time.Duration
import java.util.UUID

data class RegenerationSettings(
    /** Delay between the first trigger and the run; triggers in between coalesce. */
    val debounce: Duration,
    /** How long a claimed run may take before another worker may take it over. */
    val lease: Duration,
    /** Incidents regenerated per poll. */
    val batchSize: Int,
)

/**
 * Keeps each incident's postmortem draft up to date. Incident changes mark the incident dirty
 * ([requestRegeneration]); [processDue] (the scheduled worker) regenerates dirty incidents after the debounce,
 * one run per incident at a time. A run rebuilds the timeline section deterministically and asks the [ChatModel]
 * for the other sections; only sections still written by AI change, and a human edit made during the run wins.
 */
class PostmortemDrafting(
    private val store: PostmortemStore,
    private val queue: RegenerationQueue,
    private val incidents: IncidentReader,
    private val timeline: IncidentTimeline,
    private val users: UserDirectory,
    private val chat: ChatModel,
    private val transactions: PostmortemTransactions,
    private val clock: Clock,
    private val settings: RegenerationSettings,
) {
    private val log = LoggerFactory.getLogger(javaClass)

    /** The incident's postmortem, created (idempotently) with a deterministic timeline if missing. */
    fun ensureDraft(incident: IncidentView): Postmortem {
        store.forIncident(incident.id)?.let { return it }
        val now = clock.instant()
        val entries = timeline.list(incident.id)
        val timelineText = PostmortemComposer.timeline(entries, namesOf(entries))
        val created = Postmortem.new(UUID.randomUUID(), incident.id, incident.teamId, PostmortemComposer.title(incident), now)
        val draft =
            created.copy(sections = created.sections.map { if (it.key == SectionKey.TIMELINE) it.copy(content = timelineText) else it })
        if (store.insertIfAbsent(draft)) log.info("Postmortem {} created for incident {}", draft.id, incident.id)
        return store.forIncident(incident.id) ?: draft
    }

    /** Called on incident changes: creates the draft if needed and marks it for a debounced regeneration. */
    fun requestRegeneration(incidentId: UUID) {
        val incident = incidents.get(incidentId) ?: return
        if (ensureDraft(incident).status == PostmortemStatus.APPROVED) return
        queue.request(incidentId, clock.instant().plus(settings.debounce))
    }

    /** Runs due regenerations; returns how many ran. One failing incident does not stop the others. */
    fun processDue(): Int {
        val now = clock.instant()
        val claims = queue.claimDue(now, now.plus(settings.lease), settings.batchSize)
        claims.forEach { claim ->
            try {
                regenerate(claim.incidentId)
            } catch (exception: RuntimeException) {
                log.warn("Postmortem regeneration failed for incident {}", claim.incidentId, exception)
            } finally {
                queue.finish(claim)
            }
        }
        return claims.size
    }

    fun regenerate(incidentId: UUID) {
        val incident = incidents.get(incidentId) ?: return
        if (ensureDraft(incident).status == PostmortemStatus.APPROVED) return
        val entries = timeline.list(incidentId)
        val names = namesOf(entries)
        val generated = generate(incident, entries, names)
        val content = generated.orEmpty() + (SectionKey.TIMELINE to SectionContent(PostmortemComposer.timeline(entries, names)))
        repeat(MAX_ATTEMPTS) {
            // Re-read after the (slow) model call: sections people edited meanwhile are HUMAN now and stay untouched.
            val current = store.forIncident(incidentId) ?: return
            if (current.status == PostmortemStatus.APPROVED) return
            val now = clock.instant()
            val next =
                current.applyGenerated(content, now).copy(
                    title = PostmortemComposer.title(incident),
                    aiUnavailable = generated == null,
                    generatedAt = if (generated != null) now else current.generatedAt,
                )
            if (next == current) return
            // The revision check makes a concurrent write (e.g. a human edit) fail this update; then retry on fresh state.
            if (transactions.run { store.update(next.copy(revision = current.revision + 1), current.revision) }) {
                log.info("Postmortem {} regenerated at version {} (ai: {})", current.id, next.version, generated != null)
                return
            }
        }
        log.warn("Postmortem for incident {} kept changing; regeneration skipped until the next change", incidentId)
    }

    private fun generate(
        incident: IncidentView,
        entries: List<TimelineEntry>,
        names: Map<UUID, String>,
    ): Map<SectionKey, SectionContent>? {
        val answer =
            try {
                chat.complete(PostmortemComposer.request(incident, entries, names))
            } catch (exception: LlmUnavailable) {
                log.info("LLM unavailable for the postmortem of incident {}; kept the AI sections", incident.id)
                return null
            }
        return PostmortemComposer.parse(answer.content).also {
            if (it == null) log.warn("LLM returned an invalid postmortem draft for incident {}; ignored", incident.id)
        }
    }

    private fun namesOf(entries: List<TimelineEntry>): Map<UUID, String> =
        users.findAll(entries.mapNotNull { it.actorId }.toSet()).associate { it.id to it.fullName }

    private companion object {
        const val MAX_ATTEMPTS = 3
    }
}
