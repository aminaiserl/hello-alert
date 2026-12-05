package com.amina.helloAlert.knowledge.infrastructure

import com.amina.helloAlert.knowledge.application.ChunkMatch
import com.amina.helloAlert.knowledge.application.IndexedChunk
import com.amina.helloAlert.knowledge.application.IndexedSource
import com.amina.helloAlert.knowledge.application.KnowledgeIndex
import com.amina.helloAlert.knowledge.application.KnowledgeTransactions
import com.amina.helloAlert.knowledge.application.PlaybookStore
import com.amina.helloAlert.knowledge.application.SourceType
import com.amina.helloAlert.knowledge.application.StoredChunk
import com.amina.helloAlert.knowledge.domain.Playbook
import java.time.Instant
import java.util.Locale
import java.util.UUID
import kotlin.math.sqrt

/** In-memory [PlaybookStore] for fast unit tests. */
class InMemoryPlaybooks : PlaybookStore {
    private val playbooks = linkedMapOf<UUID, Playbook>()

    override fun insert(playbook: Playbook): Unit = synchronized(this) { playbooks[playbook.id] = playbook }

    override fun update(playbook: Playbook): Boolean =
        synchronized(this) {
            if (!playbooks.containsKey(playbook.id)) return false
            playbooks[playbook.id] = playbook
            true
        }

    override fun get(playbookId: UUID): Playbook? = synchronized(this) { playbooks[playbookId] }

    override fun listForTeam(
        teamId: UUID,
        serviceId: UUID?,
    ): List<Playbook> =
        synchronized(this) {
            playbooks.values
                .filter { it.teamId == teamId && (serviceId == null || serviceId in it.serviceIds) }
                .sortedWith(compareBy({ it.title.lowercase(Locale.ROOT) }, { it.id }))
        }

    override fun archive(
        playbookId: UUID,
        at: Instant,
    ): Boolean = synchronized(this) { playbooks.remove(playbookId) != null }
}

/**
 * In-memory [KnowledgeIndex]: exact cosine similarity and a simple word-overlap full-text match
 * (no stemming or stop words, unlike PostgreSQL).
 */
class InMemoryKnowledgeIndex : KnowledgeIndex {
    private class Entry(
        val teamId: UUID,
        val chunk: StoredChunk,
        val embedding: FloatArray?,
        val words: List<String>,
    )

    private val entries = mutableListOf<Entry>()

    override fun replace(
        source: IndexedSource,
        chunks: List<IndexedChunk>,
    ): Unit =
        synchronized(this) {
            remove(source.sourceType, source.sourceId)
            chunks.forEach {
                val stored =
                    StoredChunk(source.sourceType, source.sourceId, source.title, it.sectionId, it.heading, it.content, source.serviceIds)
                entries += Entry(source.teamId, stored, it.embedding, words("${source.title} ${it.heading} ${it.content}"))
            }
        }

    override fun remove(
        sourceType: SourceType,
        sourceId: UUID,
    ): Unit = synchronized(this) { entries.removeIf { it.chunk.sourceType == sourceType && it.chunk.sourceId == sourceId } }

    override fun nearest(
        teamId: UUID,
        embedding: FloatArray,
        limit: Int,
        sourceType: SourceType?,
    ): List<ChunkMatch> =
        synchronized(this) {
            entries
                .filter { it.teamId == teamId && it.embedding != null && (sourceType == null || it.chunk.sourceType == sourceType) }
                .map { ChunkMatch(it.chunk, cosine(embedding, it.embedding!!)) }
                .sortedByDescending { it.score }
                .take(limit)
        }

    override fun matching(
        teamId: UUID,
        query: String,
        limit: Int,
        sourceType: SourceType?,
    ): List<ChunkMatch> =
        synchronized(this) {
            val terms = words(query).toSet()
            entries
                .filter { it.teamId == teamId && (sourceType == null || it.chunk.sourceType == sourceType) }
                .map { entry -> ChunkMatch(entry.chunk, entry.words.count { it in terms }.toDouble()) }
                .filter { it.score > 0 }
                .sortedByDescending { it.score }
                .take(limit)
        }

    private fun words(text: String): List<String> = WORD.findAll(text.lowercase(Locale.ROOT)).map { it.value }.toList()

    private fun cosine(
        a: FloatArray,
        b: FloatArray,
    ): Double {
        var dot = 0.0
        var normA = 0.0
        var normB = 0.0
        for (i in a.indices) {
            dot += a[i] * b[i]
            normA += a[i] * a[i]
            normB += b[i] * b[i]
        }
        return if (normA == 0.0 || normB == 0.0) 0.0 else dot / (sqrt(normA) * sqrt(normB))
    }

    private companion object {
        val WORD = Regex("[\\p{L}\\p{N}]+")
    }
}

/** Runs blocks directly; for in-memory adapters, which have no rollback. */
class DirectKnowledgeTransactions : KnowledgeTransactions {
    override fun <T> run(block: () -> T): T = block()
}
