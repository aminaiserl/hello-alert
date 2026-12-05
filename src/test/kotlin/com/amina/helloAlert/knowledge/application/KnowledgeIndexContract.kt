package com.amina.helloAlert.knowledge.application

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.util.UUID

/** Shared behavioural contract for every [KnowledgeIndex] implementation. */
abstract class KnowledgeIndexContract {
    protected abstract val index: KnowledgeIndex

    protected abstract fun givenTeam(): UUID

    private val team by lazy { givenTeam() }

    @Test
    fun `full text finds chunks sharing a word with the query within the team only`() {
        val playbook = source(team, "Database runbook")
        index.replace(playbook, listOf(chunk("s1", "Connections", "The connection pool is exhausted"), chunk("s2", "Disk", "Disk full")))
        index.replace(source(givenTeam(), "Foreign"), listOf(chunk("s1", "Pool", "pool exhausted elsewhere")))

        val matches = index.matching(team, "pool exhausted?", 10)

        assertEquals(listOf(playbook.sourceId to "s1"), matches.map { it.chunk.sourceId to it.chunk.sectionId })
        with(matches.single().chunk) {
            assertEquals(SourceType.PLAYBOOK, sourceType)
            assertEquals("Database runbook", sourceTitle)
            assertEquals("Connections", sectionHeading)
            assertEquals("The connection pool is exhausted", content)
            assertEquals(playbook.serviceIds, serviceIds)
        }
    }

    @Test
    fun `full text matches the source title and heading and ranks more matching terms first`() {
        val source = source(team, "Kafka consumer lag")
        index.replace(
            source,
            listOf(
                chunk("s1", "Overview", "Generic words only"),
                chunk("s2", "Rebalance", "Trigger a rebalance when consumer lag grows"),
            ),
        )

        val matches = index.matching(team, "kafka rebalance", 10)

        assertEquals(listOf("s2", "s1"), matches.map { it.chunk.sectionId })
        assertTrue(matches[0].score > matches[1].score)
    }

    @Test
    fun `a query without searchable words matches nothing`() {
        index.replace(source(team, "Anything"), listOf(chunk("s1", "Heading", "content")))

        assertEquals(emptyList<ChunkMatch>(), index.matching(team, "  ?! ", 10))
    }

    @Test
    fun `nearest orders by cosine similarity and skips chunks without an embedding`() {
        val source = source(team, "Vectors")
        index.replace(
            source,
            listOf(
                chunk("s1", "Far", "far", vector(0 to 1f)),
                chunk("s2", "Near", "near", vector(0 to 1f, 1 to 4f)),
                chunk("s3", "None", "none", null),
            ),
        )
        index.replace(source(givenTeam(), "Foreign vectors"), listOf(chunk("s1", "Exact", "exact", vector(1 to 1f))))

        val matches = index.nearest(team, vector(1 to 1f), 10)

        assertEquals(listOf("s2", "s1"), matches.map { it.chunk.sectionId })
        assertTrue(matches[0].score > matches[1].score)
        assertEquals(0.0, matches[1].score, 1e-6)
    }

    @Test
    fun `respects the limit`() {
        val source = source(team, "Many")
        index.replace(source, (1..5).map { chunk("s$it", "Heading $it", "restart service $it", vector(0 to it.toFloat(), 1 to 1f)) })

        assertEquals(2, index.matching(team, "restart", 2).size)
        assertEquals(3, index.nearest(team, vector(1 to 1f), 3).size)
    }

    @Test
    fun `replacing a source drops its previous chunks and removing deletes them`() {
        val source = source(team, "Replaced")
        index.replace(source, listOf(chunk("s1", "Old", "zebra crossing", vector(0 to 1f))))

        index.replace(source.copy(title = "Replaced v2"), listOf(chunk("s1", "New", "giraffe crossing", vector(0 to 1f))))

        assertEquals(emptyList<ChunkMatch>(), index.matching(team, "zebra", 10))
        assertEquals(listOf("Replaced v2"), index.matching(team, "giraffe", 10).map { it.chunk.sourceTitle })

        index.remove(SourceType.PLAYBOOK, source.sourceId)

        assertEquals(emptyList<ChunkMatch>(), index.matching(team, "giraffe", 10))
        assertEquals(emptyList<ChunkMatch>(), index.nearest(team, vector(0 to 1f), 10))
    }

    @Test
    fun `both searches can be limited to one source type`() {
        val playbook = IndexedSource(team, SourceType.PLAYBOOK, UUID.randomUUID(), "Playbook", emptySet())
        val postmortem = IndexedSource(team, SourceType.POSTMORTEM, UUID.randomUUID(), "Postmortem", emptySet())
        index.replace(playbook, listOf(chunk("s1", "A", "walrus", vector(0 to 1f))))
        index.replace(postmortem, listOf(chunk("s1", "A", "walrus walrus", vector(0 to 1f))))

        assertEquals(2, index.matching(team, "walrus", 10).size)
        assertEquals(listOf(playbook.sourceId), index.matching(team, "walrus", 10, SourceType.PLAYBOOK).map { it.chunk.sourceId })
        assertEquals(listOf(postmortem.sourceId), index.nearest(team, vector(0 to 1f), 10, SourceType.POSTMORTEM).map { it.chunk.sourceId })
        assertEquals(listOf(playbook.sourceId), index.nearest(team, vector(0 to 1f), 10, SourceType.PLAYBOOK).map { it.chunk.sourceId })
    }

    @Test
    fun `sources are keyed by type and id`() {
        val id = UUID.randomUUID()
        index.replace(IndexedSource(team, SourceType.PLAYBOOK, id, "Playbook", emptySet()), listOf(chunk("s1", "A", "walrus")))
        index.replace(IndexedSource(team, SourceType.POSTMORTEM, id, "Postmortem", emptySet()), listOf(chunk("s1", "A", "walrus")))

        index.remove(SourceType.PLAYBOOK, id)

        assertEquals(listOf(SourceType.POSTMORTEM), index.matching(team, "walrus", 10).map { it.chunk.sourceType })
    }

    private fun source(
        teamId: UUID,
        title: String,
    ) = IndexedSource(teamId, SourceType.PLAYBOOK, UUID.randomUUID(), title, setOf(UUID.randomUUID()))

    private fun chunk(
        sectionId: String,
        heading: String,
        content: String,
        embedding: FloatArray? = null,
    ) = IndexedChunk(sectionId, heading, content, embedding)

    private fun vector(vararg entries: Pair<Int, Float>): FloatArray =
        FloatArray(KnowledgeIndex.DIMENSIONS).also { vector -> entries.forEach { (i, v) -> vector[i] = v } }
}
