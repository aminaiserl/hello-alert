package com.amina.helloAlert.postmortem.application

import com.amina.helloAlert.identity.application.Actor
import com.amina.helloAlert.identity.application.TeamAccess
import com.amina.helloAlert.identity.application.TeamAuthorization
import com.amina.helloAlert.identity.application.UserDirectory
import com.amina.helloAlert.incidents.application.IncidentNotFound
import com.amina.helloAlert.incidents.application.IncidentReader
import com.amina.helloAlert.incidents.application.IncidentTimeline
import com.amina.helloAlert.incidents.application.IncidentView
import com.amina.helloAlert.incidents.application.NewTimelineEntry
import com.amina.helloAlert.knowledge.application.KnowledgeIndexer
import com.amina.helloAlert.knowledge.application.SourceType
import com.amina.helloAlert.postmortem.domain.ApprovalPolicy
import com.amina.helloAlert.postmortem.domain.ApprovalStep
import com.amina.helloAlert.postmortem.domain.InvalidPostmortemEdit
import com.amina.helloAlert.postmortem.domain.Postmortem
import com.amina.helloAlert.postmortem.domain.PostmortemStatus
import com.amina.helloAlert.postmortem.domain.PostmortemVersionConflict
import com.amina.helloAlert.postmortem.domain.SectionContent
import com.amina.helloAlert.postmortem.domain.SectionKey
import com.amina.helloAlert.postmortem.domain.SoleApproverReason
import com.amina.helloAlert.shared.api.ApplicationException
import org.slf4j.LoggerFactory
import java.time.Clock
import java.util.UUID

data class PostmortemQuery(
    val teamId: UUID? = null,
    val status: PostmortemStatus? = null,
)

/** A postmortem with what the caller needs to review and approve it. */
data class PostmortemDetails(
    val postmortem: Postmortem,
    val incident: IncidentView,
    val policy: ApprovalPolicy,
    /** The approval still needed, or null once approved. */
    val nextStep: ApprovalStep?,
    /** Whether the caller may give the next approval now. */
    val canApprove: Boolean,
    /** Full names of active users mentioned (owner, incident responders, approvers, follow-up owners). */
    val people: Map<UUID, String>,
)

/**
 * Postmortem use cases for members of the incident's team (and the administrator): read, edit sections, approve,
 * export. Approval follows the two-person rule: first an incident responder, then the team owner (distinct
 * people). An **incident responder** is an active team member other than the owner who is the incident's
 * commander or the actor of any entry on its timeline (notes, status changes, copilot step outcomes, ...).
 * The owner's approval alone finalizes the postmortem when the owner is the incident commander or the team has
 * no other member; the approval and the `POSTMORTEM_APPROVED` timeline entry record that reason.
 */
class Postmortems(
    private val drafting: PostmortemDrafting,
    private val store: PostmortemStore,
    private val incidents: IncidentReader,
    private val timeline: IncidentTimeline,
    private val teamAccess: TeamAccess,
    private val users: UserDirectory,
    private val authorization: TeamAuthorization,
    private val indexer: KnowledgeIndexer,
    private val transactions: PostmortemTransactions,
    private val clock: Clock,
) {
    private val log = LoggerFactory.getLogger(javaClass)

    fun draft(
        actor: Actor,
        incidentId: UUID,
    ): PostmortemDetails {
        val incident = authorizedIncident(actor, incidentId)
        return details(actor, incident, drafting.ensureDraft(incident))
    }

    fun list(
        actor: Actor,
        query: PostmortemQuery,
    ): List<Postmortem> {
        val teamIds = if (actor.isAdmin) null else teamAccess.teamsOf(actor.userId).map { it.teamId }.toSet()
        return store.search(PostmortemFilter(teamIds, query.teamId, query.status), LIST_LIMIT)
    }

    fun editSection(
        actor: Actor,
        incidentId: UUID,
        key: SectionKey,
        content: SectionContent,
        expectedVersion: Long,
    ): PostmortemDetails {
        val incident = authorizedIncident(actor, incidentId)
        val members = teamAccess.membersOf(incident.teamId).map { it.userId }.toSet()
        if (content.items.any { it.ownerId != null && it.ownerId !in members }) {
            throw InvalidPostmortemEdit("A follow-up owner must be a member of the team")
        }
        drafting.ensureDraft(incident)
        val saved =
            retrying(incidentId) { current ->
                val edited = current.edit(key, content.content, content.items, expectedVersion, clock.instant())
                if (edited == current) current else edited.copy(revision = current.revision + 1)
            }
        log.info("Postmortem {} section {} edited by {} (version {})", saved.id, key, actor.userId, saved.version)
        return details(actor, incident, saved)
    }

    fun approve(
        actor: Actor,
        incidentId: UUID,
        expectedVersion: Long,
    ): PostmortemDetails {
        val incident = authorizedIncident(actor, incidentId)
        drafting.ensureDraft(incident)
        val current = store.forIncident(incidentId)!!
        val policy = policyFor(incident)
        val now = clock.instant()
        val approved = current.approve(actor.userId, expectedVersion, policy, now).copy(revision = current.revision + 1)
        transactions.run {
            if (!store.update(approved, current.revision)) throw PostmortemVersionConflict()
            if (approved.status == PostmortemStatus.APPROVED) finalize(approved, incident, actor)
        }
        log.info("Postmortem {} approved by {} ({})", approved.id, actor.userId, approved.status)
        return details(actor, incident, approved)
    }

    fun markdown(
        actor: Actor,
        incidentId: UUID,
    ): String {
        val incident = authorizedIncident(actor, incidentId)
        val postmortem = drafting.ensureDraft(incident)
        return PostmortemMarkdown.render(postmortem, namesOf(mentioned(postmortem, policyFor(incident))))
    }

    /** The approval rule for the incident as it stands now (see the class comment). */
    fun policyFor(incident: IncidentView): ApprovalPolicy {
        val ownerId = teamAccess.ownerOf(incident.teamId)?.userId
        val others =
            teamAccess
                .membersOf(incident.teamId)
                .map { it.userId }
                .filter { it != ownerId }
                .toSet()
        val actedOnIncident = (timeline.list(incident.id).mapNotNull { it.actorId } + listOfNotNull(incident.commanderId)).toSet()
        val reason =
            when {
                ownerId != null && incident.commanderId == ownerId -> SoleApproverReason.COMMANDER_IS_OWNER
                others.isEmpty() -> SoleApproverReason.NO_OTHER_MEMBER
                else -> null
            }
        return ApprovalPolicy(ownerId, others.intersect(actedOnIncident), reason)
    }

    private fun finalize(
        approved: Postmortem,
        incident: IncidentView,
        actor: Actor,
    ) {
        val reason = approved.soleApproverReason
        timeline.append(
            incident.id,
            NewTimelineEntry(
                type = "POSTMORTEM_APPROVED",
                actorId = actor.userId,
                summary = reason?.let { "Postmortem approved by the team owner alone" } ?: "Postmortem approved",
                details =
                    mapOf(
                        "postmortemId" to approved.id.toString(),
                        "version" to approved.version,
                        "approverIds" to approved.approvals.map { it.userId.toString() },
                        "singleApproverReason" to reason?.name,
                    ),
                occurredAt = approved.approvedAt!!,
            ),
        )
        val markdown = PostmortemMarkdown.render(approved, namesOf(mentioned(approved, policyFor(incident))))
        indexer.index(incident.teamId, SourceType.POSTMORTEM, approved.id, approved.title, markdown, incident.serviceIds)
    }

    /** Applies [change] to the stored postmortem, retrying when another write (e.g. a regeneration) won the race. */
    private fun retrying(
        incidentId: UUID,
        change: (Postmortem) -> Postmortem,
    ): Postmortem {
        repeat(MAX_ATTEMPTS) {
            val current = store.forIncident(incidentId) ?: throw IncidentNotFound()
            val next = change(current)
            if (next === current || transactions.run { store.update(next, current.revision) }) return next
        }
        throw PostmortemVersionConflict()
    }

    private fun details(
        actor: Actor,
        incident: IncidentView,
        postmortem: Postmortem,
    ): PostmortemDetails {
        val policy = policyFor(incident)
        val canApprove =
            try {
                postmortem.approve(actor.userId, postmortem.version, policy, clock.instant())
                true
            } catch (exception: ApplicationException) {
                false
            }
        return PostmortemDetails(
            postmortem,
            incident,
            policy,
            postmortem.nextStep(policy),
            canApprove,
            namesOf(mentioned(postmortem, policy)),
        )
    }

    private fun mentioned(
        postmortem: Postmortem,
        policy: ApprovalPolicy,
    ): Set<UUID> =
        policy.responderIds + listOfNotNull(policy.ownerId) + postmortem.approvals.map { it.userId } +
            postmortem.section(SectionKey.FOLLOW_UPS).items.mapNotNull { it.ownerId }

    private fun namesOf(userIds: Set<UUID>): Map<UUID, String> = users.findAll(userIds).associate { it.id to it.fullName }

    private fun authorizedIncident(
        actor: Actor,
        incidentId: UUID,
    ): IncidentView {
        val incident = incidents.get(incidentId) ?: throw IncidentNotFound()
        authorization.requireMember(actor, incident.teamId)
        return incident
    }

    private companion object {
        const val LIST_LIMIT = 200
        const val MAX_ATTEMPTS = 3
    }
}
