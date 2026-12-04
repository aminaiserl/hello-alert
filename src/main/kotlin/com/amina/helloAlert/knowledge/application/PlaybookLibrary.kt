package com.amina.helloAlert.knowledge.application

import com.amina.helloAlert.identity.application.Actor
import com.amina.helloAlert.identity.application.TeamAuthorization
import com.amina.helloAlert.knowledge.domain.Playbook
import com.amina.helloAlert.knowledge.domain.PlaybookRules
import com.amina.helloAlert.servicecatalog.application.ServiceDirectory
import com.amina.helloAlert.shared.api.NotFound
import com.amina.helloAlert.shared.api.ValidationFailed
import java.time.Clock
import java.util.UUID

data class PlaybookDraft(
    val title: String,
    val markdown: String,
    val serviceIds: Set<UUID>,
)

data class KnowledgeQuery(
    val query: String,
    val limit: Int = 8,
    val serviceId: UUID? = null,
)

/**
 * Playbook use cases. Team members read playbooks and search the team's knowledge; the team owner or
 * the administrator creates, overwrites and archives them. Saving parses the Markdown and re-indexes
 * its sections in the same transaction (embeddings are computed before it starts).
 */
class PlaybookLibrary(
    private val store: PlaybookStore,
    private val index: KnowledgeIndex,
    private val knowledge: KnowledgeBase,
    private val services: ServiceDirectory,
    private val authorization: TeamAuthorization,
    private val transactions: KnowledgeTransactions,
    private val clock: Clock,
) {
    fun list(
        actor: Actor,
        teamId: UUID,
        serviceId: UUID?,
    ): List<Playbook> {
        authorization.requireMember(actor, teamId)
        return store.listForTeam(teamId, serviceId)
    }

    fun get(
        actor: Actor,
        playbookId: UUID,
    ): Playbook {
        val playbook = store.get(playbookId) ?: throw PlaybookNotFound()
        authorization.requireMember(actor, playbook.teamId)
        return playbook
    }

    fun create(
        actor: Actor,
        teamId: UUID,
        draft: PlaybookDraft,
    ): Playbook {
        authorization.requireOwner(actor, teamId)
        val now = clock.instant()
        val playbook = validated(Playbook(UUID.randomUUID(), teamId, "", "", emptySet(), now, now), draft)
        val chunks = chunksOf(playbook)
        transactions.run {
            store.insert(playbook)
            index.replace(sourceOf(playbook), chunks)
        }
        return playbook
    }

    /** Overwrites title, Markdown and service tags; there is no version history. */
    fun update(
        actor: Actor,
        playbookId: UUID,
        draft: PlaybookDraft,
    ): Playbook {
        val current = store.get(playbookId) ?: throw PlaybookNotFound()
        authorization.requireOwner(actor, current.teamId)
        val playbook = validated(current.copy(updatedAt = clock.instant()), draft)
        val chunks = chunksOf(playbook)
        transactions.run {
            if (!store.update(playbook)) throw PlaybookNotFound()
            index.replace(sourceOf(playbook), chunks)
        }
        return playbook
    }

    fun archive(
        actor: Actor,
        playbookId: UUID,
    ) {
        val current = store.get(playbookId) ?: throw PlaybookNotFound()
        authorization.requireOwner(actor, current.teamId)
        transactions.run {
            if (!store.archive(playbookId, clock.instant())) throw PlaybookNotFound()
            index.remove(SourceType.PLAYBOOK, playbookId)
        }
    }

    fun search(
        actor: Actor,
        teamId: UUID,
        query: KnowledgeQuery,
    ): List<KnowledgeHit> {
        authorization.requireMember(actor, teamId)
        val text = query.query.trim()
        when {
            text.isEmpty() -> throw InvalidKnowledgeQuery("A search query is required")
            text.length > MAX_QUERY_LENGTH -> throw InvalidKnowledgeQuery("A search query has at most $MAX_QUERY_LENGTH characters")
            query.limit !in 1..MAX_LIMIT -> throw InvalidKnowledgeQuery("The limit must be between 1 and $MAX_LIMIT")
        }
        return knowledge.search(teamId, text, query.limit, query.serviceId)
    }

    private fun validated(
        base: Playbook,
        draft: PlaybookDraft,
    ): Playbook {
        val title = PlaybookRules.normalizeTitle(draft.title)
        val problem =
            PlaybookRules.titleProblem(title)
                ?: PlaybookRules.markdownProblem(draft.markdown)
                ?: PlaybookRules.serviceTagsProblem(draft.serviceIds)
                ?: serviceProblem(base.teamId, draft.serviceIds)
        if (problem != null) throw InvalidPlaybook(problem)
        return base.copy(title = title, markdown = draft.markdown, serviceIds = draft.serviceIds)
    }

    private fun serviceProblem(
        teamId: UUID,
        serviceIds: Set<UUID>,
    ): String? =
        if (serviceIds.all { services.find(it)?.teamId == teamId }) null else "Service tags must be active services of the playbook's team"

    private fun sourceOf(playbook: Playbook) =
        IndexedSource(playbook.teamId, SourceType.PLAYBOOK, playbook.id, playbook.title, playbook.serviceIds)

    private fun chunksOf(playbook: Playbook) = knowledge.chunksFor(sourceOf(playbook), PlaybookMarkdown.parse(playbook.markdown))

    private companion object {
        const val MAX_QUERY_LENGTH = 4_000
        const val MAX_LIMIT = 50
    }
}

/** [PlaybookCatalog] over the playbook store; sections are parsed from the stored Markdown (deterministic). */
class StoredPlaybookCatalog(
    private val store: PlaybookStore,
) : PlaybookCatalog {
    override fun get(playbookId: UUID): PlaybookDocument? = store.get(playbookId)?.let(::document)

    override fun listForTeam(
        teamId: UUID,
        serviceId: UUID?,
    ): List<PlaybookDocument> = store.listForTeam(teamId, serviceId).map(::document)

    private fun document(playbook: Playbook) =
        PlaybookDocument(
            id = playbook.id,
            teamId = playbook.teamId,
            title = playbook.title,
            serviceIds = playbook.serviceIds,
            sections = PlaybookMarkdown.parse(playbook.markdown),
            updatedAt = playbook.updatedAt,
        )
}

class InvalidPlaybook(
    message: String,
) : ValidationFailed("INVALID_PLAYBOOK", message)

class InvalidKnowledgeQuery(
    message: String,
) : ValidationFailed("INVALID_KNOWLEDGE_QUERY", message)

class PlaybookNotFound : NotFound("PLAYBOOK_NOT_FOUND", "No active playbook was found")
