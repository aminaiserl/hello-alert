package com.amina.helloAlert.knowledge.application

import com.amina.helloAlert.integrations.llm.EmbeddingModel
import com.amina.helloAlert.integrations.llm.HashingEmbeddingModel
import com.amina.helloAlert.integrations.llm.LlmUnavailable
import com.amina.helloAlert.knowledge.infrastructure.InMemoryKnowledgeIndex
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.util.UUID

class KnowledgeBaseTest {
    private val index = InMemoryKnowledgeIndex()
    private val embeddings = SwitchableEmbeddings(HashingEmbeddingModel())
    private val knowledge = KnowledgeBase(index, embeddings)
    private val team = UUID.randomUUID()

    @Test
    fun `indexes each section and finds it with source references`() {
        val postmortem = UUID.randomUUID()
        knowledge.index(
            team,
            SourceType.POSTMORTEM,
            postmortem,
            "Checkout outage",
            "Summary first.\n\n# Root cause\nThe connection pool was exhausted.\n\n# Resolution\nRaised the pool size.",
            emptySet(),
        )

        val hits = knowledge.search(team, "connection pool exhausted")

        val top = hits.first()
        assertEquals(SourceType.POSTMORTEM, top.sourceType)
        assertEquals(postmortem, top.sourceId)
        assertEquals("Checkout outage", top.sourceTitle)
        assertEquals("s2", top.sectionId)
        assertEquals("Root cause", top.sectionHeading)
        assertEquals("# Root cause\nThe connection pool was exhausted.", top.excerpt)
        assertTrue(top.score > 0)
    }

    @Test
    fun `search can be limited to one source type`() {
        val playbook = UUID.randomUUID()
        knowledge.index(team, SourceType.PLAYBOOK, playbook, "Pool runbook", "# Pool\nconnection pool exhausted", emptySet())
        repeat(3) {
            knowledge.index(team, SourceType.POSTMORTEM, UUID.randomUUID(), "Pool outage", "# Pool\nconnection pool exhausted", emptySet())
        }

        val hits = knowledge.search(team, "connection pool exhausted", limit = 2, sourceType = SourceType.PLAYBOOK)

        assertEquals(listOf(playbook), hits.map { it.sourceId })
        assertEquals(2, knowledge.search(team, "connection pool exhausted", limit = 2, sourceType = SourceType.POSTMORTEM).size)
    }

    @Test
    fun `a preamble hit is labelled with the source title`() {
        knowledge.index(team, SourceType.PLAYBOOK, UUID.randomUUID(), "Payments", "Escalate to finance on refunds.", emptySet())

        assertEquals("Payments", knowledge.search(team, "refunds").single().sectionHeading)
    }

    @Test
    fun `chunks found by both vector and full text rank above chunks found by one`() {
        embeddings.override = { texts -> texts.map { if (it.contains("restart")) axis(0) else axis(0, 1) } }
        knowledge.index(
            team,
            SourceType.PLAYBOOK,
            UUID.randomUUID(),
            "Runbook",
            "# Restart pods\nrestart pods with kubectl\n# Unrelated\nnothing here",
            emptySet(),
        )

        val hits = knowledge.search(team, "restart")

        assertEquals(listOf("s1", "s2"), hits.map { it.sectionId })
        assertEquals(2.0 / 61, hits[0].score, 1e-9)
        assertEquals(1.0 / 62, hits[1].score, 1e-9)
    }

    @Test
    fun `hits tagged with the requested service are boosted`() {
        val service = UUID.randomUUID()
        val untagged = UUID.randomUUID()
        val tagged = UUID.randomUUID()
        embeddings.failing = true
        knowledge.index(team, SourceType.PLAYBOOK, untagged, "Disk A", "# Disk\ndisk full disk full", emptySet())
        knowledge.index(team, SourceType.PLAYBOOK, tagged, "Disk B", "# Disk\ndisk full", setOf(service))

        assertEquals(listOf(untagged, tagged), knowledge.search(team, "disk full").map { it.sourceId })
        assertEquals(listOf(tagged, untagged), knowledge.search(team, "disk full", serviceId = service).map { it.sourceId })
    }

    @Test
    fun `indexing and search still work by full text when embeddings fail`() {
        embeddings.failing = true
        val source = UUID.randomUUID()

        knowledge.index(team, SourceType.PLAYBOOK, source, "Certificates", "# Rotate\nrotate the tls certificate", emptySet())

        assertEquals(listOf(source), knowledge.search(team, "tls certificate").map { it.sourceId })
    }

    @Test
    fun `embeddings of the wrong size are not stored`() {
        knowledge.index(team, SourceType.PLAYBOOK, UUID.randomUUID(), "Short", "# A\nalpha", emptySet())
        embeddings.override = { texts -> texts.map { FloatArray(3) { 1f } } }
        knowledge.index(team, SourceType.PLAYBOOK, UUID.randomUUID(), "Wrong", "# B\nbeta", emptySet())

        assertEquals(1, index.nearest(team, axis(0), 10).size)
    }

    @Test
    fun `vector candidates unrelated to the query are ignored`() {
        knowledge.index(team, SourceType.PLAYBOOK, UUID.randomUUID(), "Kafka", "# Lag\nconsumer lag grows", emptySet())

        assertEquals(emptyList<KnowledgeHit>(), knowledge.search(team, "certificate"))
    }

    @Test
    fun `search is scoped to the team and limited`() {
        repeat(5) { knowledge.index(team, SourceType.PLAYBOOK, UUID.randomUUID(), "Book $it", "# Deploy\ndeploy rollback", emptySet()) }
        knowledge.index(UUID.randomUUID(), SourceType.PLAYBOOK, UUID.randomUUID(), "Foreign", "# Deploy\ndeploy rollback", emptySet())

        assertEquals(3, knowledge.search(team, "deploy rollback", limit = 3).size)
        assertTrue(knowledge.search(team, "deploy rollback", limit = 50).none { it.sourceTitle == "Foreign" })
        assertEquals(emptyList<KnowledgeHit>(), knowledge.search(team, "   "))
    }

    @Test
    fun `excerpts are bounded`() {
        knowledge.index(team, SourceType.PLAYBOOK, UUID.randomUUID(), "Long", "# Long\n" + "word ".repeat(1_000), emptySet())

        val excerpt = knowledge.search(team, "word").single().excerpt

        assertEquals(KnowledgeHit.MAX_EXCERPT_LENGTH, excerpt.length)
        assertTrue(excerpt.endsWith("…"))
    }

    @Test
    fun `re-indexing replaces a source and removing deletes it`() {
        val source = UUID.randomUUID()
        knowledge.index(team, SourceType.POSTMORTEM, source, "Outage", "# Cause\nzebra", emptySet())
        knowledge.index(team, SourceType.POSTMORTEM, source, "Outage", "# Cause\ngiraffe", emptySet())

        assertEquals(emptyList<KnowledgeHit>(), knowledge.search(team, "zebra"))
        assertEquals(1, knowledge.search(team, "giraffe").size)

        knowledge.remove(SourceType.POSTMORTEM, source)

        assertEquals(emptyList<KnowledgeHit>(), knowledge.search(team, "giraffe"))
    }

    private fun axis(vararg indexes: Int) = FloatArray(KnowledgeIndex.DIMENSIONS).also { v -> indexes.forEach { v[it] = 1f } }

    private class SwitchableEmbeddings(
        private val delegate: EmbeddingModel,
    ) : EmbeddingModel {
        var failing = false
        var override: ((List<String>) -> List<FloatArray>)? = null
        override val modelId = "test"
        override val dimensions = KnowledgeIndex.DIMENSIONS

        override fun embed(texts: List<String>): List<FloatArray> {
            if (failing) throw LlmUnavailable("down")
            return override?.invoke(texts) ?: delegate.embed(texts)
        }
    }
}
