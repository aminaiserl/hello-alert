package com.amina.helloAlert.postmortem.api

import com.amina.helloAlert.identity.application.CurrentActor
import com.amina.helloAlert.postmortem.application.PostmortemDetails
import com.amina.helloAlert.postmortem.application.PostmortemQuery
import com.amina.helloAlert.postmortem.application.Postmortems
import com.amina.helloAlert.postmortem.domain.ApprovalStep
import com.amina.helloAlert.postmortem.domain.FollowUpItem
import com.amina.helloAlert.postmortem.domain.Postmortem
import com.amina.helloAlert.postmortem.domain.PostmortemStatus
import com.amina.helloAlert.postmortem.domain.Section
import com.amina.helloAlert.postmortem.domain.SectionContent
import com.amina.helloAlert.postmortem.domain.SectionKey
import com.amina.helloAlert.postmortem.domain.SectionSource
import com.amina.helloAlert.postmortem.domain.SoleApproverReason
import com.amina.helloAlert.shared.api.ValidationFailed
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.security.SecurityRequirement
import io.swagger.v3.oas.annotations.tags.Tag
import org.springframework.http.MediaType
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import java.time.Instant
import java.util.UUID

@RestController
@Tag(name = "postmortem")
class PostmortemController(
    private val currentActor: CurrentActor,
    private val postmortems: Postmortems,
) {
    @GetMapping("/api/v1/postmortems")
    @Operation(
        summary = "Postmortems of the caller's teams, most recently updated first",
        security = [SecurityRequirement(name = "basicAuth")],
    )
    fun list(
        @RequestParam(required = false) teamId: UUID?,
        @RequestParam(required = false) status: PostmortemStatus?,
    ): List<PostmortemSummaryResponse> =
        postmortems.list(currentActor.get(), PostmortemQuery(teamId, status)).map(PostmortemSummaryResponse::from)

    @GetMapping("/api/v1/incidents/{incidentId}/postmortem")
    @Operation(summary = "The incident's postmortem draft (team members)", security = [SecurityRequirement(name = "basicAuth")])
    fun get(
        @PathVariable incidentId: UUID,
    ): PostmortemResponse = PostmortemResponse.from(postmortems.draft(currentActor.get(), incidentId))

    @PutMapping("/api/v1/incidents/{incidentId}/postmortem/sections/{section}")
    @Operation(summary = "Edit one section (team members)", security = [SecurityRequirement(name = "basicAuth")])
    fun editSection(
        @PathVariable incidentId: UUID,
        @PathVariable section: String,
        @RequestBody request: EditPostmortemSectionRequest,
    ): PostmortemResponse {
        val key = SectionKey.fromApiName(section) ?: throw UnknownPostmortemSection(section)
        val content = SectionContent(request.content.orEmpty(), request.items.orEmpty().map { FollowUpItem(it.text, it.ownerId) })
        return PostmortemResponse.from(postmortems.editSection(currentActor.get(), incidentId, key, content, request.version))
    }

    @PostMapping("/api/v1/incidents/{incidentId}/postmortem/approvals")
    @Operation(summary = "Approve the postmortem at a version (two-person rule)", security = [SecurityRequirement(name = "basicAuth")])
    fun approve(
        @PathVariable incidentId: UUID,
        @RequestBody request: ApprovePostmortemRequest,
    ): PostmortemResponse = PostmortemResponse.from(postmortems.approve(currentActor.get(), incidentId, request.version))

    @GetMapping("/api/v1/incidents/{incidentId}/postmortem.md")
    @Operation(summary = "The postmortem as Markdown (team members)", security = [SecurityRequirement(name = "basicAuth")])
    fun markdown(
        @PathVariable incidentId: UUID,
    ): ResponseEntity<String> =
        ResponseEntity
            .ok()
            .contentType(MediaType("text", "markdown", Charsets.UTF_8))
            .header("Content-Disposition", "attachment; filename=\"postmortem-$incidentId.md\"")
            .body(postmortems.markdown(currentActor.get(), incidentId))
}

class UnknownPostmortemSection(
    name: String,
) : ValidationFailed(
        "UNKNOWN_POSTMORTEM_SECTION",
        "Unknown section '${name.take(40)}'; use one of ${SectionKey.entries.joinToString { it.apiName }}",
    )

data class FollowUpItemDto(
    val text: String,
    val ownerId: UUID?,
)

data class EditPostmortemSectionRequest(
    val version: Long,
    /** Text of a section; ignored for followUps. */
    val content: String?,
    /** Items of the followUps section; ignored for other sections. */
    val items: List<FollowUpItemDto>?,
)

data class ApprovePostmortemRequest(
    val version: Long,
)

data class PostmortemPersonResponse(
    val userId: UUID,
    val fullName: String?,
)

data class PostmortemSectionResponse(
    val key: String,
    val title: String,
    val content: String,
    val items: List<FollowUpItemDto>,
    val source: SectionSource,
    val updatedAt: Instant,
) {
    companion object {
        fun from(section: Section) =
            PostmortemSectionResponse(
                section.key.apiName,
                section.key.title,
                section.content,
                section.items.map { FollowUpItemDto(it.text, it.ownerId) },
                section.source,
                section.updatedAt,
            )
    }
}

data class PostmortemApprovalResponse(
    val userId: UUID,
    val fullName: String?,
    val step: ApprovalStep,
    val version: Long,
    val approvedAt: Instant,
)

data class PostmortemApprovalStatusResponse(
    /** The approval still needed, or null once approved. */
    val nextStep: ApprovalStep?,
    val canApprove: Boolean,
    val soleApproverReason: SoleApproverReason?,
    val owner: PostmortemPersonResponse?,
    val eligibleResponders: List<PostmortemPersonResponse>,
    val approvals: List<PostmortemApprovalResponse>,
)

data class PostmortemResponse(
    val id: UUID,
    val incidentId: UUID,
    val teamId: UUID,
    val title: String,
    val status: PostmortemStatus,
    val version: Long,
    val sections: List<PostmortemSectionResponse>,
    val approval: PostmortemApprovalStatusResponse,
    val createdAt: Instant,
    val updatedAt: Instant,
    val approvedAt: Instant?,
    val generatedAt: Instant?,
    val aiUnavailable: Boolean,
) {
    companion object {
        fun from(details: PostmortemDetails): PostmortemResponse {
            val p = details.postmortem
            val person = { id: UUID -> PostmortemPersonResponse(id, details.people[id]) }
            return PostmortemResponse(
                p.id,
                p.incidentId,
                p.teamId,
                p.title,
                p.status,
                p.version,
                p.sections.map(PostmortemSectionResponse::from),
                PostmortemApprovalStatusResponse(
                    details.nextStep,
                    details.canApprove,
                    if (p.status == PostmortemStatus.APPROVED) p.soleApproverReason else details.policy.soleApproverReason,
                    details.policy.ownerId?.let(person),
                    details.policy.responderIds
                        .map(person)
                        .sortedBy { it.fullName.orEmpty() },
                    p.approvals.map {
                        PostmortemApprovalResponse(
                            it.userId,
                            details.people[it.userId],
                            it.step,
                            it.version,
                            it.approvedAt,
                        )
                    },
                ),
                p.createdAt,
                p.updatedAt,
                p.approvedAt,
                p.generatedAt,
                p.aiUnavailable,
            )
        }
    }
}

data class PostmortemSummaryResponse(
    val id: UUID,
    val incidentId: UUID,
    val teamId: UUID,
    val title: String,
    val status: PostmortemStatus,
    val version: Long,
    val updatedAt: Instant,
    val approvedAt: Instant?,
) {
    companion object {
        fun from(p: Postmortem) =
            PostmortemSummaryResponse(p.id, p.incidentId, p.teamId, p.title, p.status, p.version, p.updatedAt, p.approvedAt)
    }
}
