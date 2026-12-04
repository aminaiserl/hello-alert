package com.amina.helloAlert.knowledge.api

import com.amina.helloAlert.identity.application.CurrentActor
import com.amina.helloAlert.knowledge.application.KnowledgeHit
import com.amina.helloAlert.knowledge.application.KnowledgeQuery
import com.amina.helloAlert.knowledge.application.PlaybookCommand
import com.amina.helloAlert.knowledge.application.PlaybookDraft
import com.amina.helloAlert.knowledge.application.PlaybookLibrary
import com.amina.helloAlert.knowledge.application.PlaybookMarkdown
import com.amina.helloAlert.knowledge.application.PlaybookSection
import com.amina.helloAlert.knowledge.application.SourceType
import com.amina.helloAlert.knowledge.domain.Playbook
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.security.SecurityRequirement
import io.swagger.v3.oas.annotations.tags.Tag
import org.springframework.http.HttpStatus
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController
import java.time.Instant
import java.util.UUID

@RestController
@Tag(name = "knowledge")
class PlaybookController(
    private val currentActor: CurrentActor,
    private val library: PlaybookLibrary,
) {
    @GetMapping("/api/v1/teams/{teamId}/playbooks")
    @Operation(summary = "List the team's active playbooks (team members)", security = [SecurityRequirement(name = "basicAuth")])
    fun list(
        @PathVariable teamId: UUID,
        @RequestParam(required = false) serviceId: UUID?,
    ): List<PlaybookSummaryResponse> = library.list(currentActor.get(), teamId, serviceId).map(PlaybookSummaryResponse::from)

    @PostMapping("/api/v1/teams/{teamId}/playbooks")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Create a playbook (team owner or administrator)", security = [SecurityRequirement(name = "basicAuth")])
    fun create(
        @PathVariable teamId: UUID,
        @RequestBody request: PlaybookRequest,
    ): PlaybookResponse = PlaybookResponse.from(library.create(currentActor.get(), teamId, request.toDraft()))

    @GetMapping("/api/v1/playbooks/{playbookId}")
    @Operation(summary = "Get a playbook with its parsed sections (team members)", security = [SecurityRequirement(name = "basicAuth")])
    fun get(
        @PathVariable playbookId: UUID,
    ): PlaybookResponse = PlaybookResponse.from(library.get(currentActor.get(), playbookId))

    @PutMapping("/api/v1/playbooks/{playbookId}")
    @Operation(summary = "Overwrite a playbook (team owner or administrator)", security = [SecurityRequirement(name = "basicAuth")])
    fun update(
        @PathVariable playbookId: UUID,
        @RequestBody request: PlaybookRequest,
    ): PlaybookResponse = PlaybookResponse.from(library.update(currentActor.get(), playbookId, request.toDraft()))

    @PostMapping("/api/v1/playbooks/{playbookId}/archive")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Archive a playbook (team owner or administrator)", security = [SecurityRequirement(name = "basicAuth")])
    fun archive(
        @PathVariable playbookId: UUID,
    ) = library.archive(currentActor.get(), playbookId)

    @PostMapping("/api/v1/teams/{teamId}/knowledge/search")
    @Operation(summary = "Hybrid search over the team's knowledge (team members)", security = [SecurityRequirement(name = "basicAuth")])
    fun search(
        @PathVariable teamId: UUID,
        @RequestBody request: KnowledgeSearchRequest,
    ): List<KnowledgeHitResponse> =
        library
            .search(currentActor.get(), teamId, KnowledgeQuery(request.query, request.limit ?: 8, request.serviceId))
            .map(KnowledgeHitResponse::from)
}

data class PlaybookRequest(
    val title: String,
    val markdown: String,
    val serviceIds: Set<UUID> = emptySet(),
) {
    fun toDraft() = PlaybookDraft(title, markdown, serviceIds)
}

data class KnowledgeSearchRequest(
    val query: String,
    val limit: Int? = null,
    val serviceId: UUID? = null,
)

data class PlaybookSummaryResponse(
    val id: UUID,
    val teamId: UUID,
    val title: String,
    val serviceIds: List<UUID>,
    val createdAt: Instant,
    val updatedAt: Instant,
) {
    companion object {
        fun from(playbook: Playbook) =
            with(playbook) { PlaybookSummaryResponse(id, teamId, title, serviceIds.sorted(), createdAt, updatedAt) }
    }
}

data class PlaybookResponse(
    val id: UUID,
    val teamId: UUID,
    val title: String,
    val markdown: String,
    val serviceIds: List<UUID>,
    val sections: List<PlaybookSectionResponse>,
    val createdAt: Instant,
    val updatedAt: Instant,
) {
    companion object {
        fun from(playbook: Playbook) =
            with(playbook) {
                PlaybookResponse(
                    id,
                    teamId,
                    title,
                    markdown,
                    serviceIds.sorted(),
                    PlaybookMarkdown.parse(markdown).map(PlaybookSectionResponse::from),
                    createdAt,
                    updatedAt,
                )
            }
    }
}

data class PlaybookSectionResponse(
    val id: String,
    val heading: String,
    val level: Int,
    val markdown: String,
    val commands: List<PlaybookCommandResponse>,
) {
    companion object {
        fun from(section: PlaybookSection) =
            with(section) { PlaybookSectionResponse(id, heading, level, markdown, commands.map(PlaybookCommandResponse::from)) }
    }
}

data class PlaybookCommandResponse(
    val id: String,
    val language: String?,
    val template: String,
    val placeholders: List<String>,
) {
    companion object {
        fun from(command: PlaybookCommand) = with(command) { PlaybookCommandResponse(id, language, template, placeholders) }
    }
}

data class KnowledgeHitResponse(
    val sourceType: SourceType,
    val sourceId: UUID,
    val sourceTitle: String,
    val sectionId: String,
    val sectionHeading: String,
    val excerpt: String,
    val score: Double,
) {
    companion object {
        fun from(hit: KnowledgeHit) =
            with(hit) { KnowledgeHitResponse(sourceType, sourceId, sourceTitle, sectionId, sectionHeading, excerpt, score) }
    }
}
