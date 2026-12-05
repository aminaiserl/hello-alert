package com.amina.helloAlert.postmortem.infrastructure

import com.amina.helloAlert.postmortem.application.PostmortemFilter
import com.amina.helloAlert.postmortem.application.PostmortemStore
import com.amina.helloAlert.postmortem.application.PostmortemTransactions
import com.amina.helloAlert.postmortem.application.RegenerationClaim
import com.amina.helloAlert.postmortem.application.RegenerationQueue
import com.amina.helloAlert.postmortem.domain.Approval
import com.amina.helloAlert.postmortem.domain.ApprovalStep
import com.amina.helloAlert.postmortem.domain.FollowUpItem
import com.amina.helloAlert.postmortem.domain.Postmortem
import com.amina.helloAlert.postmortem.domain.PostmortemStatus
import com.amina.helloAlert.postmortem.domain.Section
import com.amina.helloAlert.postmortem.domain.SectionKey
import com.amina.helloAlert.postmortem.domain.SectionSource
import com.amina.helloAlert.postmortem.domain.SoleApproverReason
import org.jooq.DSLContext
import org.jooq.Record
import org.springframework.stereotype.Component
import org.springframework.stereotype.Repository
import tools.jackson.databind.json.JsonMapper
import java.sql.Timestamp
import java.time.Instant
import java.util.UUID

/** PostgreSQL [PostmortemStore] (`V800__postmortem_drafts.sql`); sections and approvals are JSONB. */
@Repository
class JooqPostmortemStore(
    private val dsl: DSLContext,
) : PostmortemStore {
    private val json: JsonMapper = JsonMapper.builder().build()

    override fun insertIfAbsent(postmortem: Postmortem): Boolean =
        dsl.execute(
            """
            INSERT INTO postmortems (id, incident_id, team_id, title, status, version, revision, sections, approvals,
                sole_approver_reason, created_at, updated_at, approved_at, generated_at, ai_unavailable)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?::jsonb, ?::jsonb, ?, ?, ?, ?, ?, ?)
            ON CONFLICT (incident_id) DO NOTHING
            """.trimIndent(),
            postmortem.id,
            postmortem.incidentId,
            postmortem.teamId,
            postmortem.title,
            postmortem.status.name,
            postmortem.version,
            postmortem.revision,
            sectionsJson(postmortem.sections),
            approvalsJson(postmortem.approvals),
            postmortem.soleApproverReason?.name,
            Timestamp.from(postmortem.createdAt),
            Timestamp.from(postmortem.updatedAt),
            postmortem.approvedAt?.let(Timestamp::from),
            postmortem.generatedAt?.let(Timestamp::from),
            postmortem.aiUnavailable,
        ) == 1

    override fun get(postmortemId: UUID): Postmortem? =
        dsl.fetchOptional("$SELECT WHERE id = ?", postmortemId).map(::toPostmortem).orElse(null)

    override fun forIncident(incidentId: UUID): Postmortem? =
        dsl.fetchOptional("$SELECT WHERE incident_id = ?", incidentId).map(::toPostmortem).orElse(null)

    override fun update(
        postmortem: Postmortem,
        expectedRevision: Long,
    ): Boolean =
        dsl.execute(
            """
            UPDATE postmortems SET title = ?, status = ?, version = ?, revision = ?, sections = ?::jsonb, approvals = ?::jsonb,
                sole_approver_reason = ?, updated_at = ?, approved_at = ?, generated_at = ?, ai_unavailable = ?
            WHERE id = ? AND revision = ?
            """.trimIndent(),
            postmortem.title,
            postmortem.status.name,
            postmortem.version,
            postmortem.revision,
            sectionsJson(postmortem.sections),
            approvalsJson(postmortem.approvals),
            postmortem.soleApproverReason?.name,
            Timestamp.from(postmortem.updatedAt),
            postmortem.approvedAt?.let(Timestamp::from),
            postmortem.generatedAt?.let(Timestamp::from),
            postmortem.aiUnavailable,
            postmortem.id,
            expectedRevision,
        ) == 1

    override fun search(
        filter: PostmortemFilter,
        limit: Int,
    ): List<Postmortem> =
        dsl
            .fetch(
                """
                $SELECT
                WHERE (?::boolean OR team_id = ANY(?::uuid[]))
                  AND (?::uuid IS NULL OR team_id = ?::uuid)
                  AND (?::text IS NULL OR status = ?::text)
                ORDER BY updated_at DESC, id
                LIMIT ?
                """.trimIndent(),
                filter.teamIds == null,
                filter.teamIds.orEmpty().joinToString(",", "{", "}"),
                filter.teamId,
                filter.teamId,
                filter.status?.name,
                filter.status?.name,
                limit,
            ).map(::toPostmortem)

    private fun sectionsJson(sections: List<Section>): String =
        json.writeValueAsString(
            sections.map { section ->
                mapOf(
                    "key" to section.key.name,
                    "content" to section.content,
                    "items" to section.items.map { mapOf("text" to it.text, "ownerId" to it.ownerId?.toString()) },
                    "source" to section.source.name,
                    "updatedAt" to section.updatedAt.toString(),
                    "changedInVersion" to section.changedInVersion,
                )
            },
        )

    private fun approvalsJson(approvals: List<Approval>): String =
        json.writeValueAsString(
            approvals.map {
                mapOf(
                    "userId" to it.userId.toString(),
                    "step" to it.step.name,
                    "version" to it.version,
                    "approvedAt" to it.approvedAt.toString(),
                )
            },
        )

    @Suppress("UNCHECKED_CAST")
    private fun documents(text: String): List<Map<String, Any?>> = json.readValue(text, List::class.java) as List<Map<String, Any?>>

    @Suppress("UNCHECKED_CAST")
    private fun toPostmortem(record: Record) =
        Postmortem(
            id = record.get("id", UUID::class.java),
            incidentId = record.get("incident_id", UUID::class.java),
            teamId = record.get("team_id", UUID::class.java),
            title = record.get("title", String::class.java),
            status = PostmortemStatus.valueOf(record.get("status", String::class.java)),
            version = record.get("version", Long::class.java),
            revision = record.get("revision", Long::class.java),
            sections =
                documents(record.get("sections", String::class.java)).map { doc ->
                    Section(
                        key = SectionKey.valueOf(doc["key"] as String),
                        content = doc["content"] as String,
                        items =
                            (doc["items"] as List<Map<String, Any?>>).map {
                                FollowUpItem(it["text"] as String, (it["ownerId"] as String?)?.let(UUID::fromString))
                            },
                        source = SectionSource.valueOf(doc["source"] as String),
                        updatedAt = Instant.parse(doc["updatedAt"] as String),
                        changedInVersion = (doc["changedInVersion"] as Number).toLong(),
                    )
                },
            approvals =
                documents(record.get("approvals", String::class.java)).map {
                    Approval(
                        userId = UUID.fromString(it["userId"] as String),
                        step = ApprovalStep.valueOf(it["step"] as String),
                        version = (it["version"] as Number).toLong(),
                        approvedAt = Instant.parse(it["approvedAt"] as String),
                    )
                },
            soleApproverReason = record.get("sole_approver_reason", String::class.java)?.let(SoleApproverReason::valueOf),
            createdAt = record.get("created_at", Timestamp::class.java).toInstant(),
            updatedAt = record.get("updated_at", Timestamp::class.java).toInstant(),
            approvedAt = record.get("approved_at", Timestamp::class.java)?.toInstant(),
            generatedAt = record.get("generated_at", Timestamp::class.java)?.toInstant(),
            aiUnavailable = record.get("ai_unavailable", Boolean::class.java),
        )

    private companion object {
        const val SELECT =
            "SELECT id, incident_id, team_id, title, status, version, revision, sections::text AS sections, " +
                "approvals::text AS approvals, " +
                "sole_approver_reason, created_at, updated_at, approved_at, generated_at, ai_unavailable FROM postmortems"
    }
}

/** PostgreSQL [RegenerationQueue]: due rows are claimed with `FOR UPDATE SKIP LOCKED`, so several instances can poll. */
@Repository
class JooqRegenerationQueue(
    private val dsl: DSLContext,
) : RegenerationQueue {
    override fun request(
        incidentId: UUID,
        dueAt: Instant,
    ) {
        dsl.execute(
            """
            INSERT INTO postmortem_regenerations AS r (incident_id, requested, done, due_at) VALUES (?, 1, 0, ?)
            ON CONFLICT (incident_id) DO UPDATE SET
                requested = r.requested + 1,
                due_at = CASE WHEN r.requested = r.done THEN EXCLUDED.due_at ELSE r.due_at END
            """.trimIndent(),
            incidentId,
            Timestamp.from(dueAt),
        )
    }

    override fun claimDue(
        now: Instant,
        leaseUntil: Instant,
        limit: Int,
    ): List<RegenerationClaim> =
        dsl.transactionResult { config ->
            val tx = config.dsl()
            val claims =
                tx
                    .fetch(
                        """
                        SELECT incident_id, requested FROM postmortem_regenerations
                        WHERE requested > done AND due_at <= ? AND (leased_until IS NULL OR leased_until <= ?)
                        ORDER BY due_at, incident_id
                        LIMIT ?
                        FOR UPDATE SKIP LOCKED
                        """.trimIndent(),
                        Timestamp.from(now),
                        Timestamp.from(now),
                        limit,
                    ).map { RegenerationClaim(it.get("incident_id", UUID::class.java), it.get("requested", Long::class.java)) }
            claims.forEach {
                tx.execute(
                    "UPDATE postmortem_regenerations SET leased_until = ? WHERE incident_id = ?",
                    Timestamp.from(leaseUntil),
                    it.incidentId,
                )
            }
            claims
        }

    override fun finish(claim: RegenerationClaim) {
        dsl.transaction { config ->
            val tx = config.dsl()
            tx.execute(
                "UPDATE postmortem_regenerations SET done = GREATEST(done, ?), leased_until = NULL WHERE incident_id = ?",
                claim.ticket,
                claim.incidentId,
            )
            tx.execute("DELETE FROM postmortem_regenerations WHERE incident_id = ? AND requested = done", claim.incidentId)
        }
    }
}

/** Runs the block in one database transaction; jOOQ calls inside it (also other modules') join that transaction. */
@Component
class JooqPostmortemTransactions(
    private val dsl: DSLContext,
) : PostmortemTransactions {
    override fun <T> run(block: () -> T): T = dsl.transactionResult { _ -> block() }
}
