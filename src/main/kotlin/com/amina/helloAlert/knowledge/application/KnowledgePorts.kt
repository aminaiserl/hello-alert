package com.amina.helloAlert.knowledge.application

import com.amina.helloAlert.knowledge.domain.Playbook
import java.time.Instant
import java.util.UUID

/** Persistence port for playbooks. Only active (not archived) playbooks are visible. */
interface PlaybookStore {
    fun insert(playbook: Playbook)

    /** Overwrites an active playbook. False if none is active with that id. */
    fun update(playbook: Playbook): Boolean

    fun get(playbookId: UUID): Playbook?

    /** Active playbooks of the team ordered by title (case-insensitive), optionally only those tagged with [serviceId]. */
    fun listForTeam(
        teamId: UUID,
        serviceId: UUID?,
    ): List<Playbook>

    /** Soft-deletes the playbook. False if none is active with that id. */
    fun archive(
        playbookId: UUID,
        at: Instant,
    ): Boolean
}

/** A document whose sections are indexed for retrieval. Keyed by ([sourceType], [sourceId]). */
data class IndexedSource(
    val teamId: UUID,
    val sourceType: SourceType,
    val sourceId: UUID,
    val title: String,
    val serviceIds: Set<UUID>,
)

/** One section of a source. [embedding] is null when the embedding model was unavailable. */
class IndexedChunk(
    val sectionId: String,
    val heading: String,
    val content: String,
    val embedding: FloatArray?,
)

data class StoredChunk(
    val sourceType: SourceType,
    val sourceId: UUID,
    val sourceTitle: String,
    val sectionId: String,
    val sectionHeading: String,
    val content: String,
    val serviceIds: Set<UUID>,
)

/** A candidate chunk with an adapter-specific relevance score (higher is better). */
data class ChunkMatch(
    val chunk: StoredChunk,
    val score: Double,
)

/** Search index port: stores section chunks and returns ranked candidates for one team. */
interface KnowledgeIndex {
    /** Atomically replaces every chunk of the source. */
    fun replace(
        source: IndexedSource,
        chunks: List<IndexedChunk>,
    )

    fun remove(
        sourceType: SourceType,
        sourceId: UUID,
    )

    /** Team chunks with an embedding, nearest by cosine first; the score is the cosine similarity. Null [sourceType] = all. */
    fun nearest(
        teamId: UUID,
        embedding: FloatArray,
        limit: Int,
        sourceType: SourceType? = null,
    ): List<ChunkMatch>

    /** Team chunks whose title, heading or content contains any word of [query], best match first. Null [sourceType] = all. */
    fun matching(
        teamId: UUID,
        query: String,
        limit: Int,
        sourceType: SourceType? = null,
    ): List<ChunkMatch>

    companion object {
        /** Length of stored embeddings (`vector(1536)`). */
        const val DIMENSIONS = 1536
    }
}

/** Runs a block atomically (one database transaction in production). */
interface KnowledgeTransactions {
    fun <T> run(block: () -> T): T
}
