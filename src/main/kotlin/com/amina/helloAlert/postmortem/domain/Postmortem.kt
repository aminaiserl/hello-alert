package com.amina.helloAlert.postmortem.domain

import com.amina.helloAlert.shared.api.Conflict
import com.amina.helloAlert.shared.api.Forbidden
import com.amina.helloAlert.shared.api.ValidationFailed
import java.time.Instant
import java.util.UUID

/** The sections of a postmortem, in document order. [apiName] is the key used in the REST API. */
enum class SectionKey(
    val apiName: String,
    val title: String,
) {
    SUMMARY("summary", "Summary"),
    CUSTOMER_IMPACT("customerImpact", "Customer impact"),
    DETECTION("detection", "Detection"),
    TIMELINE("timeline", "Timeline"),
    RESPONSE("response", "Response"),
    ROOT_CAUSE("rootCause", "Root cause"),
    RESOLUTION("resolution", "Resolution"),
    FOLLOW_UPS("followUps", "Follow-ups"),
    ;

    companion object {
        fun fromApiName(name: String): SectionKey? = entries.firstOrNull { it.apiName == name }
    }
}

/** Who last wrote a section: the assistant (or the deterministic timeline builder), or a person. */
enum class SectionSource { AI, HUMAN }

enum class PostmortemStatus { DRAFT, APPROVED }

enum class ApprovalStep { RESPONDER, OWNER }

/** Why the owner's approval alone finalized the postmortem (recorded for audit). */
enum class SoleApproverReason { COMMANDER_IS_OWNER, NO_OTHER_MEMBER }

data class FollowUpItem(
    val text: String,
    val ownerId: UUID?,
)

/** Content of one section: text, or follow-up [items] for [SectionKey.FOLLOW_UPS]. */
data class SectionContent(
    val content: String,
    val items: List<FollowUpItem> = emptyList(),
)

data class Section(
    val key: SectionKey,
    val content: String,
    val items: List<FollowUpItem>,
    val source: SectionSource,
    val updatedAt: Instant,
    /** The postmortem version in which this section last changed (for per-section optimistic concurrency). */
    val changedInVersion: Long,
)

data class Approval(
    val userId: UUID,
    val step: ApprovalStep,
    /** The postmortem version that was approved. */
    val version: Long,
    val approvedAt: Instant,
)

/**
 * Who may approve, evaluated by the application layer at approval time. [responderIds] are the incident
 * responders (see `PostmortemApprovals`); a non-null [soleApproverReason] means the owner's approval alone finalizes.
 */
data class ApprovalPolicy(
    val ownerId: UUID?,
    val responderIds: Set<UUID>,
    val soleApproverReason: SoleApproverReason?,
)

/**
 * The postmortem of one incident. [version] counts content changes (edits and regenerations) and binds
 * approvals; [revision] counts every stored write and guards the store against lost updates.
 */
data class Postmortem(
    val id: UUID,
    val incidentId: UUID,
    val teamId: UUID,
    val title: String,
    val status: PostmortemStatus,
    val version: Long,
    val revision: Long,
    val sections: List<Section>,
    val approvals: List<Approval>,
    val soleApproverReason: SoleApproverReason?,
    val createdAt: Instant,
    val updatedAt: Instant,
    val approvedAt: Instant?,
    /** When the assistant last produced content; null if it never did. */
    val generatedAt: Instant?,
    /** True when the last regeneration could not reach the LLM (the deterministic part was still refreshed). */
    val aiUnavailable: Boolean,
) {
    fun section(key: SectionKey): Section = sections.first { it.key == key }

    /** A person's edit: the section becomes [SectionSource.HUMAN] and collected approvals are cleared. */
    fun edit(
        key: SectionKey,
        content: String,
        items: List<FollowUpItem>,
        expectedVersion: Long,
        now: Instant,
    ): Postmortem {
        requireDraft()
        if (expectedVersion > version || section(key).changedInVersion > expectedVersion) throw PostmortemVersionConflict()
        val normalized = normalize(key, SectionContent(content, items))
        return withSections(mapOf(key to normalized), SectionSource.HUMAN, now) { true } ?: this
    }

    /** Applies generated content to sections still written by AI. Returns this instance when nothing changes. */
    fun applyGenerated(
        generated: Map<SectionKey, SectionContent>,
        now: Instant,
    ): Postmortem {
        if (status == PostmortemStatus.APPROVED) return this
        val normalized = generated.mapValues { (key, value) -> normalize(key, value, truncate = true) }
        return withSections(normalized, SectionSource.AI, now) { it.source == SectionSource.AI } ?: this
    }

    fun approve(
        userId: UUID,
        expectedVersion: Long,
        policy: ApprovalPolicy,
        now: Instant,
    ): Postmortem {
        if (status == PostmortemStatus.APPROVED) throw PostmortemAlreadyApproved()
        if (expectedVersion != version) throw PostmortemVersionConflict()
        if (approvals.any { it.userId == userId }) throw DuplicateApprover()
        val step = nextStep(policy)
        when (step) {
            ApprovalStep.RESPONDER -> {
                if (userId == policy.ownerId) throw ResponderApprovalRequired()
                if (userId !in policy.responderIds) throw NotAnIncidentResponder()
            }
            ApprovalStep.OWNER, null -> if (userId != policy.ownerId) throw OwnerApprovalRequired()
        }
        val approval = Approval(userId, step ?: ApprovalStep.OWNER, version, now)
        val collected = approvals + approval
        return if (approval.step == ApprovalStep.OWNER) {
            copy(
                approvals = collected,
                status = PostmortemStatus.APPROVED,
                approvedAt = now,
                updatedAt = now,
                soleApproverReason = policy.soleApproverReason,
            )
        } else {
            copy(approvals = collected, updatedAt = now)
        }
    }

    /** The approval still needed under [policy], or null once approved. */
    fun nextStep(policy: ApprovalPolicy): ApprovalStep? =
        when {
            status == PostmortemStatus.APPROVED -> null
            policy.soleApproverReason != null -> ApprovalStep.OWNER
            approvals.none { it.step == ApprovalStep.RESPONDER } -> ApprovalStep.RESPONDER
            else -> ApprovalStep.OWNER
        }

    private fun requireDraft() {
        if (status == PostmortemStatus.APPROVED) throw PostmortemLocked()
    }

    private fun withSections(
        changes: Map<SectionKey, SectionContent>,
        source: SectionSource,
        now: Instant,
        writable: (Section) -> Boolean,
    ): Postmortem? {
        val nextVersion = version + 1
        var changed = false
        val updated =
            sections.map { section ->
                val change = changes[section.key]
                if (change == null || !writable(section)) return@map section
                val same = section.content == change.content && section.items == change.items && section.source == source
                if (same) return@map section
                changed = true
                section.copy(
                    content = change.content,
                    items = change.items,
                    source = source,
                    updatedAt = now,
                    changedInVersion = nextVersion,
                )
            }
        if (!changed) return null
        return copy(
            sections = updated,
            version = nextVersion,
            approvals = emptyList(),
            updatedAt = now,
        )
    }

    private fun normalize(
        key: SectionKey,
        value: SectionContent,
        truncate: Boolean = false,
    ): SectionContent {
        val content = value.content.trim()
        val items =
            if (key == SectionKey.FOLLOW_UPS) {
                value.items.map { it.copy(text = it.text.trim()) }.filter { it.text.isNotEmpty() }
            } else {
                emptyList()
            }
        if (truncate) {
            return SectionContent(
                content.take(MAX_SECTION_LENGTH),
                items.take(MAX_FOLLOW_UPS).map { it.copy(text = it.text.take(MAX_FOLLOW_UP_LENGTH)) },
            )
        }
        if (content.length > MAX_SECTION_LENGTH) throw InvalidPostmortemEdit("A section has at most $MAX_SECTION_LENGTH characters")
        if (items.size > MAX_FOLLOW_UPS) throw InvalidPostmortemEdit("There are at most $MAX_FOLLOW_UPS follow-up items")
        if (items.any { it.text.length > MAX_FOLLOW_UP_LENGTH }) {
            throw InvalidPostmortemEdit("A follow-up item has at most $MAX_FOLLOW_UP_LENGTH characters")
        }
        return SectionContent(content, items)
    }

    companion object {
        const val MAX_SECTION_LENGTH = 20_000
        const val MAX_FOLLOW_UPS = 50
        const val MAX_FOLLOW_UP_LENGTH = 500

        fun new(
            id: UUID,
            incidentId: UUID,
            teamId: UUID,
            title: String,
            now: Instant,
        ) = Postmortem(
            id = id,
            incidentId = incidentId,
            teamId = teamId,
            title = title,
            status = PostmortemStatus.DRAFT,
            version = 1,
            revision = 0,
            sections = SectionKey.entries.map { Section(it, "", emptyList(), SectionSource.AI, now, 1) },
            approvals = emptyList(),
            soleApproverReason = null,
            createdAt = now,
            updatedAt = now,
            approvedAt = null,
            generatedAt = null,
            aiUnavailable = false,
        )
    }
}

class InvalidPostmortemEdit(
    message: String,
) : ValidationFailed("INVALID_POSTMORTEM_EDIT", message)

class PostmortemVersionConflict :
    Conflict("POSTMORTEM_VERSION_CONFLICT", "The postmortem changed in the meantime. Reload and try again.")

class PostmortemLocked : Conflict("POSTMORTEM_LOCKED", "The postmortem is approved and can no longer be edited")

class PostmortemAlreadyApproved : Conflict("POSTMORTEM_ALREADY_APPROVED", "The postmortem is already approved")

class DuplicateApprover : Conflict("DUPLICATE_APPROVER", "You already approved this postmortem; a different person must approve next")

class ResponderApprovalRequired : Conflict("RESPONDER_APPROVAL_REQUIRED", "An incident responder must approve before the team owner")

class NotAnIncidentResponder :
    Forbidden(
        "NOT_AN_INCIDENT_RESPONDER",
        "Only an incident responder (a team member who acted on the incident) can give the first approval",
    )

class OwnerApprovalRequired : Forbidden("OWNER_APPROVAL_REQUIRED", "Only the team owner can give this approval")
