package com.amina.helloAlert.knowledge.application

import java.time.Instant
import java.util.UUID

/*
 * Public knowledge API used by other modules (copilot, postmortem). See docs/BUILD_PLAN.md
 * "Public module APIs → knowledge (WP-A4)". None of these check permissions: callers authorize
 * the actor for the team first.
 */

interface KnowledgeRetriever {
    /**
     * Team-scoped hybrid search (pgvector cosine + Postgres full text, fused by reciprocal rank) over
     * playbook sections and approved postmortems. Hits whose source is tagged with [serviceId] are boosted.
     * Works without embeddings (full text only) when the embedding model is unavailable. With [sourceType],
     * only that kind of source is searched (so many similar postmortems cannot crowd out the playbooks).
     */
    fun search(
        teamId: UUID,
        query: String,
        limit: Int = 8,
        serviceId: UUID? = null,
        sourceType: SourceType? = null,
    ): List<KnowledgeHit>
}

data class KnowledgeHit(
    val sourceType: SourceType,
    /** Playbook id or postmortem id. */
    val sourceId: UUID,
    val sourceTitle: String,
    /** Stable within the source while it is unchanged, e.g. "s3"; deep link with `#s3`. */
    val sectionId: String,
    /** The section heading; the source title for a preamble section without a heading. */
    val sectionHeading: String,
    /** Markdown of the section, bounded to [MAX_EXCERPT_LENGTH] characters. */
    val excerpt: String,
    val score: Double,
) {
    companion object {
        const val MAX_EXCERPT_LENGTH = 2_000
    }
}

enum class SourceType { PLAYBOOK, POSTMORTEM }

interface PlaybookCatalog {
    /** The active (not archived) playbook, parsed into sections and commands. */
    fun get(playbookId: UUID): PlaybookDocument?

    /** The team's active playbooks ordered by title, optionally only those tagged with [serviceId]. */
    fun listForTeam(
        teamId: UUID,
        serviceId: UUID? = null,
    ): List<PlaybookDocument>
}

data class PlaybookDocument(
    val id: UUID,
    val teamId: UUID,
    val title: String,
    val serviceIds: Set<UUID>,
    val sections: List<PlaybookSection>,
    val updatedAt: Instant,
)

data class PlaybookSection(
    /** "s1", "s2", ... in document order; a non-blank preamble before the first heading is "s1" with level 0. */
    val id: String,
    /** Heading text without the `#` markers; empty for the preamble. */
    val heading: String,
    /** 1–6 for ATX headings, 0 for the preamble. */
    val level: Int,
    /** The section's Markdown including its heading line. */
    val markdown: String,
    val commands: List<PlaybookCommand>,
)

data class PlaybookCommand(
    /** "<sectionId>.c<n>", stable while the playbook is unchanged. */
    val id: String,
    /** First word of the fence info string, e.g. "bash"; null without one. */
    val language: String?,
    /** Exact code block text (fence indentation removed, no trailing newline). */
    val template: String,
    /** Distinct names found in the template, in order: `<name>`, `{{name}}`, `${NAME}`. */
    val placeholders: List<String>,
)

interface KnowledgeIndexer {
    /** Upserts a non-playbook document (used by postmortem on approval). Idempotent by (sourceType, sourceId). */
    fun index(
        teamId: UUID,
        sourceType: SourceType,
        sourceId: UUID,
        title: String,
        markdown: String,
        serviceIds: Set<UUID>,
    )

    fun remove(
        sourceType: SourceType,
        sourceId: UUID,
    )
}
