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
import org.jooq.DSLContext
import org.jooq.Record
import org.jooq.impl.DSL
import org.springframework.stereotype.Component
import org.springframework.stereotype.Repository
import java.sql.Timestamp
import java.time.Instant
import java.util.UUID

/** PostgreSQL [PlaybookStore]; service tags live in `knowledge_playbook_services`. */
@Repository
class JooqPlaybooks(
    private val dsl: DSLContext,
) : PlaybookStore {
    override fun insert(playbook: Playbook) {
        dsl.transaction { configuration ->
            val tx = DSL.using(configuration)
            tx.execute(
                """
                INSERT INTO knowledge_playbooks (id, team_id, title, markdown, created_at, updated_at)
                VALUES (?, ?, ?, ?, ?, ?)
                """.trimIndent(),
                playbook.id,
                playbook.teamId,
                playbook.title,
                playbook.markdown,
                Timestamp.from(playbook.createdAt),
                Timestamp.from(playbook.updatedAt),
            )
            insertTags(tx, playbook)
        }
    }

    override fun update(playbook: Playbook): Boolean =
        dsl.transactionResult { configuration ->
            val tx = DSL.using(configuration)
            val updated =
                tx.execute(
                    "UPDATE knowledge_playbooks SET title = ?, markdown = ?, updated_at = ? WHERE id = ? AND deleted_at IS NULL",
                    playbook.title,
                    playbook.markdown,
                    Timestamp.from(playbook.updatedAt),
                    playbook.id,
                ) == 1
            if (updated) {
                tx.execute("DELETE FROM knowledge_playbook_services WHERE playbook_id = ?", playbook.id)
                insertTags(tx, playbook)
            }
            updated
        }

    override fun get(playbookId: UUID): Playbook? =
        dsl
            .fetchOptional("$SELECT_PLAYBOOK WHERE p.id = ? AND p.deleted_at IS NULL", playbookId)
            .map(::toPlaybook)
            .orElse(null)

    override fun listForTeam(
        teamId: UUID,
        serviceId: UUID?,
    ): List<Playbook> =
        dsl
            .fetch(
                """
                $SELECT_PLAYBOOK
                WHERE p.team_id = ? AND p.deleted_at IS NULL
                  AND (?::uuid IS NULL OR EXISTS (
                    SELECT 1 FROM knowledge_playbook_services f WHERE f.playbook_id = p.id AND f.service_id = ?::uuid))
                ORDER BY LOWER(p.title) COLLATE "C", p.id
                """.trimIndent(),
                teamId,
                serviceId,
                serviceId,
            ).map(::toPlaybook)

    override fun archive(
        playbookId: UUID,
        at: Instant,
    ): Boolean =
        dsl.execute(
            "UPDATE knowledge_playbooks SET deleted_at = ? WHERE id = ? AND deleted_at IS NULL",
            Timestamp.from(at),
            playbookId,
        ) == 1

    private fun insertTags(
        tx: DSLContext,
        playbook: Playbook,
    ) {
        playbook.serviceIds.forEach {
            tx.execute("INSERT INTO knowledge_playbook_services (playbook_id, service_id) VALUES (?, ?)", playbook.id, it)
        }
    }

    private fun toPlaybook(record: Record) =
        Playbook(
            id = record.get("id", UUID::class.java),
            teamId = record.get("team_id", UUID::class.java),
            title = record.get("title", String::class.java),
            markdown = record.get("markdown", String::class.java),
            serviceIds = uuidSet(record.get("service_ids", String::class.java)),
            createdAt = record.get("created_at", Timestamp::class.java).toInstant(),
            updatedAt = record.get("updated_at", Timestamp::class.java).toInstant(),
        )

    private companion object {
        val SELECT_PLAYBOOK =
            """
            SELECT p.id, p.team_id, p.title, p.markdown, p.created_at, p.updated_at,
                   (SELECT string_agg(s.service_id::text, ',') FROM knowledge_playbook_services s WHERE s.playbook_id = p.id)
                     AS service_ids
            FROM knowledge_playbooks p
            """.trimIndent()
    }
}

/**
 * PostgreSQL [KnowledgeIndex]: pgvector cosine search over an HNSW index (with iterative scans so the
 * team filter still yields enough rows) and English full text over a generated `tsvector` column.
 */
@Repository
class JooqKnowledgeIndex(
    private val dsl: DSLContext,
) : KnowledgeIndex {
    override fun replace(
        source: IndexedSource,
        chunks: List<IndexedChunk>,
    ) {
        dsl.transaction { configuration ->
            val tx = DSL.using(configuration)
            deleteSource(tx, source.sourceType, source.sourceId)
            chunks.forEachIndexed { position, chunk ->
                tx.execute(
                    """
                    INSERT INTO knowledge_chunks (id, team_id, source_type, source_id, source_title, service_ids,
                        section_id, section_heading, position, content, embedding)
                    VALUES (?, ?, ?, ?, ?, ?::uuid[], ?, ?, ?, ?, ?::vector)
                    """.trimIndent(),
                    UUID.randomUUID(),
                    source.teamId,
                    source.sourceType.name,
                    source.sourceId,
                    source.title,
                    "{" + source.serviceIds.joinToString(",") + "}",
                    chunk.sectionId,
                    chunk.heading,
                    position,
                    chunk.content,
                    chunk.embedding?.let(::vectorLiteral),
                )
            }
        }
    }

    override fun remove(
        sourceType: SourceType,
        sourceId: UUID,
    ) {
        deleteSource(dsl, sourceType, sourceId)
    }

    override fun nearest(
        teamId: UUID,
        embedding: FloatArray,
        limit: Int,
        sourceType: SourceType?,
    ): List<ChunkMatch> {
        val vector = vectorLiteral(embedding)
        return dsl.transactionResult { configuration ->
            val tx = DSL.using(configuration)
            // Keep scanning the HNSW graph until enough rows pass the team filter (pgvector >= 0.8).
            tx.execute("SET LOCAL hnsw.iterative_scan = strict_order")
            tx
                .fetch(
                    """
                    $SELECT_CHUNK, 1 - (c.embedding <=> ?::vector) AS score
                    FROM knowledge_chunks c
                    WHERE c.team_id = ? AND c.embedding IS NOT NULL AND (?::text IS NULL OR c.source_type = ?)
                    ORDER BY c.embedding <=> ?::vector
                    LIMIT ?
                    """.trimIndent(),
                    vector,
                    teamId,
                    sourceType?.name,
                    sourceType?.name,
                    vector,
                    limit,
                ).map(::toMatch)
        }
    }

    override fun matching(
        teamId: UUID,
        query: String,
        limit: Int,
        sourceType: SourceType?,
    ): List<ChunkMatch> =
        dsl
            .fetch(
                """
                $SELECT_CHUNK, ts_rank_cd(c.search_tsv, q.query) AS score
                FROM knowledge_chunks c,
                     (SELECT replace(plainto_tsquery('english', ?)::text, ' & ', ' | ')::tsquery AS query) q
                WHERE c.team_id = ? AND c.search_tsv @@ q.query AND (?::text IS NULL OR c.source_type = ?)
                ORDER BY score DESC, c.source_id, c.position
                LIMIT ?
                """.trimIndent(),
                query,
                teamId,
                sourceType?.name,
                sourceType?.name,
                limit,
            ).map(::toMatch)

    private fun deleteSource(
        context: DSLContext,
        sourceType: SourceType,
        sourceId: UUID,
    ) {
        context.execute("DELETE FROM knowledge_chunks WHERE source_type = ? AND source_id = ?", sourceType.name, sourceId)
    }

    private fun toMatch(record: Record) =
        ChunkMatch(
            chunk =
                StoredChunk(
                    sourceType = SourceType.valueOf(record.get("source_type", String::class.java)),
                    sourceId = record.get("source_id", UUID::class.java),
                    sourceTitle = record.get("source_title", String::class.java),
                    sectionId = record.get("section_id", String::class.java),
                    sectionHeading = record.get("section_heading", String::class.java),
                    content = record.get("content", String::class.java),
                    serviceIds = uuidSet(record.get("service_ids", String::class.java)),
                ),
            score = record.get("score", Double::class.java),
        )

    private fun vectorLiteral(embedding: FloatArray): String = embedding.joinToString(",", "[", "]")

    private companion object {
        val SELECT_CHUNK =
            """
            SELECT c.source_type, c.source_id, c.source_title, c.section_id, c.section_heading, c.content,
                   array_to_string(c.service_ids, ',') AS service_ids
            """.trimIndent()
    }
}

/** Runs the block in one database transaction; jOOQ calls inside it join that transaction. */
@Component
class JooqKnowledgeTransactions(
    private val dsl: DSLContext,
) : KnowledgeTransactions {
    override fun <T> run(block: () -> T): T = dsl.transactionResult { _ -> block() }
}

private fun uuidSet(csv: String?): Set<UUID> =
    csv
        ?.split(',')
        ?.filter(String::isNotEmpty)
        ?.map(UUID::fromString)
        ?.toSet()
        .orEmpty()
