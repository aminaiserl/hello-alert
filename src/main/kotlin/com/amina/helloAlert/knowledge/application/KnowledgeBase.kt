package com.amina.helloAlert.knowledge.application

import com.amina.helloAlert.integrations.llm.EmbeddingModel
import org.slf4j.LoggerFactory
import java.util.UUID

/**
 * Indexes documents section by section and answers hybrid searches: candidates from vector similarity
 * and from full text are fused by reciprocal rank (RRF), then hits tagged with the requested service
 * are boosted. Embedding failures never block indexing or search; they only lose the vector signal.
 */
class KnowledgeBase(
    private val index: KnowledgeIndex,
    private val embeddings: EmbeddingModel,
) : KnowledgeIndexer,
    KnowledgeRetriever {
    private val log = LoggerFactory.getLogger(javaClass)

    override fun index(
        teamId: UUID,
        sourceType: SourceType,
        sourceId: UUID,
        title: String,
        markdown: String,
        serviceIds: Set<UUID>,
    ) {
        val source = IndexedSource(teamId, sourceType, sourceId, title, serviceIds)
        index.replace(source, chunksFor(source, PlaybookMarkdown.parse(markdown)))
    }

    override fun remove(
        sourceType: SourceType,
        sourceId: UUID,
    ) = index.remove(sourceType, sourceId)

    /** Builds the chunks of a parsed source, with embeddings when the model is available. */
    fun chunksFor(
        source: IndexedSource,
        sections: List<PlaybookSection>,
    ): List<IndexedChunk> {
        val vectors = embedOrNull(sections.map { embeddingText(source.title, it) }, "${source.sourceType} ${source.sourceId}")
        return sections.mapIndexed { i, section -> IndexedChunk(section.id, section.heading, section.markdown, vectors?.get(i)) }
    }

    override fun search(
        teamId: UUID,
        query: String,
        limit: Int,
        serviceId: UUID?,
        sourceType: SourceType?,
    ): List<KnowledgeHit> {
        val text = query.trim().take(MAX_QUERY_LENGTH)
        if (text.isEmpty() || limit < 1) return emptyList()
        val candidates = maxOf(limit * 3, MIN_CANDIDATES)
        val vector = embedOrNull(listOf(text), "search")?.single()
        val byVector = vector?.let { index.nearest(teamId, it, candidates, sourceType) }.orEmpty().filter { it.score > MIN_SIMILARITY }
        val byText = index.matching(teamId, text, candidates, sourceType)

        val fused = linkedMapOf<ChunkKey, Pair<StoredChunk, Double>>()
        listOf(byVector, byText).forEach { ranking ->
            ranking.forEachIndexed { rank, match ->
                val key = ChunkKey(match.chunk.sourceType, match.chunk.sourceId, match.chunk.sectionId)
                val previous = fused[key]?.second ?: 0.0
                fused[key] = match.chunk to previous + 1.0 / (RRF_K + rank + 1)
            }
        }
        return fused.values
            .map { (chunk, score) -> hit(chunk, if (serviceId != null && serviceId in chunk.serviceIds) score * SERVICE_BOOST else score) }
            .sortedByDescending { it.score }
            .take(limit)
    }

    private fun hit(
        chunk: StoredChunk,
        score: Double,
    ) = KnowledgeHit(
        sourceType = chunk.sourceType,
        sourceId = chunk.sourceId,
        sourceTitle = chunk.sourceTitle,
        sectionId = chunk.sectionId,
        sectionHeading = chunk.sectionHeading.ifEmpty { chunk.sourceTitle },
        excerpt = excerpt(chunk.content),
        score = score,
    )

    private fun excerpt(content: String): String =
        if (content.length <= KnowledgeHit.MAX_EXCERPT_LENGTH) content else content.take(KnowledgeHit.MAX_EXCERPT_LENGTH - 1) + "…"

    private fun embeddingText(
        title: String,
        section: PlaybookSection,
    ): String = "$title\n${section.heading}\n${section.markdown}".take(MAX_EMBEDDING_INPUT)

    /** One vector per text, or null when the model fails. Vectors of the wrong size or without direction are dropped. */
    private fun embedOrNull(
        texts: List<String>,
        label: String,
    ): List<FloatArray?>? {
        if (texts.isEmpty()) return emptyList()
        return try {
            embeddings.embed(texts).map { vector ->
                vector.takeIf { it.size == KnowledgeIndex.DIMENSIONS && it.any { value -> value != 0f } }
            }
        } catch (exception: RuntimeException) {
            // Ids and exception type only: never log document or query text.
            log.warn("Embedding failed for {} ({}); continuing without vectors", label, exception.javaClass.simpleName)
            null
        }
    }

    private data class ChunkKey(
        val sourceType: SourceType,
        val sourceId: UUID,
        val sectionId: String,
    )

    private companion object {
        const val RRF_K = 60
        const val MIN_CANDIDATES = 20
        const val MIN_SIMILARITY = 0.0
        const val SERVICE_BOOST = 1.5
        const val MAX_QUERY_LENGTH = 4_000
        const val MAX_EMBEDDING_INPUT = 8_000
    }
}
