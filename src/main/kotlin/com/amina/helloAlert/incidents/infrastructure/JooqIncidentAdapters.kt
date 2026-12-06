package com.amina.helloAlert.incidents.infrastructure

import com.amina.helloAlert.incidents.application.Incident
import com.amina.helloAlert.incidents.application.IncidentFilter
import com.amina.helloAlert.incidents.application.IncidentStatus
import com.amina.helloAlert.incidents.application.IncidentStore
import com.amina.helloAlert.incidents.application.IncidentTransactions
import com.amina.helloAlert.incidents.application.NewTimelineEntry
import com.amina.helloAlert.incidents.application.TimelineEntry
import com.amina.helloAlert.incidents.application.TimelineStore
import org.jooq.DSLContext
import org.jooq.Record
import org.springframework.stereotype.Component
import org.springframework.stereotype.Repository
import tools.jackson.databind.json.JsonMapper
import java.sql.Timestamp
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.UUID

/** PostgreSQL [IncidentStore] (tables from `V600__incidents.sql`). */
@Repository
class JooqIncidentStore(
    private val dsl: DSLContext,
) : IncidentStore {
    override fun nextNumber(teamId: UUID): Long =
        dsl
            .fetchValue(
                """
                INSERT INTO incident_counters (team_id, last_number) VALUES (?, 1)
                ON CONFLICT (team_id) DO UPDATE SET last_number = incident_counters.last_number + 1
                RETURNING last_number
                """.trimIndent(),
                teamId,
            ).let { (it as Number).toLong() }

    override fun insert(incident: Incident) {
        dsl.execute(
            """
            INSERT INTO incidents (id, team_id, number, title, status, severity, severity_overridden, commander_id, created_by,
                opened_at, updated_at, resolved_at, closed_at)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
            """.trimIndent(),
            incident.id,
            incident.teamId,
            incident.number,
            incident.title,
            incident.status.name,
            incident.severity,
            incident.severityOverridden,
            incident.commanderId,
            incident.createdBy,
            Timestamp.from(incident.openedAt),
            Timestamp.from(incident.updatedAt),
            incident.resolvedAt?.let(Timestamp::from),
            incident.closedAt?.let(Timestamp::from),
        )
    }

    override fun get(incidentId: UUID): Incident? =
        dsl.fetchOptional("$SELECT_INCIDENT WHERE i.id = ?", incidentId).map(::toIncident).orElse(null)

    override fun update(
        incident: Incident,
        expected: IncidentStatus,
    ): Boolean =
        dsl.execute(
            """
            UPDATE incidents SET title = ?, status = ?, severity = ?, severity_overridden = ?, commander_id = ?, updated_at = ?,
                resolved_at = ?, closed_at = ?
            WHERE id = ? AND status = ?
            """.trimIndent(),
            incident.title,
            incident.status.name,
            incident.severity,
            incident.severityOverridden,
            incident.commanderId,
            Timestamp.from(incident.updatedAt),
            incident.resolvedAt?.let(Timestamp::from),
            incident.closedAt?.let(Timestamp::from),
            incident.id,
            expected.name,
        ) == 1

    override fun search(
        filter: IncidentFilter,
        limit: Int,
    ): List<Incident> =
        dsl
            .fetch(
                """
                $SELECT_INCIDENT
                WHERE (?::boolean OR i.team_id = ANY(?::uuid[]))
                  AND (?::uuid IS NULL OR i.team_id = ?::uuid)
                  AND (?::text IS NULL OR i.status = ?::text)
                  AND (?::uuid IS NULL OR EXISTS (SELECT 1 FROM incident_alerts a WHERE a.incident_id = i.id AND a.alert_id = ?::uuid))
                ORDER BY i.opened_at DESC, i.seq DESC
                LIMIT ?
                """.trimIndent(),
                filter.teamIds == null,
                filter.teamIds.orEmpty().joinToString(",", "{", "}"),
                filter.teamId,
                filter.teamId,
                filter.status?.name,
                filter.status?.name,
                filter.alertId,
                filter.alertId,
                limit,
            ).map(::toIncident)

    override fun link(
        incidentId: UUID,
        alertId: UUID,
        at: Instant,
    ): Boolean =
        dsl.execute(
            "INSERT INTO incident_alerts (incident_id, alert_id, linked_at) VALUES (?, ?, ?) ON CONFLICT DO NOTHING",
            incidentId,
            alertId,
            Timestamp.from(at),
        ) == 1

    override fun unlink(
        incidentId: UUID,
        alertId: UUID,
    ): Boolean = dsl.execute("DELETE FROM incident_alerts WHERE incident_id = ? AND alert_id = ?", incidentId, alertId) == 1

    override fun alertIds(incidentId: UUID): List<UUID> =
        dsl.fetch("SELECT alert_id FROM incident_alerts WHERE incident_id = ? ORDER BY seq", incidentId).map {
            it.get("alert_id", UUID::class.java)
        }

    override fun incidentOf(alertId: UUID): UUID? =
        dsl
            .fetchOptional("SELECT incident_id FROM incident_alerts WHERE alert_id = ?", alertId)
            .map { it.get("incident_id", UUID::class.java) }
            .orElse(null)

    private fun toIncident(record: Record) =
        Incident(
            id = record.get("id", UUID::class.java),
            teamId = record.get("team_id", UUID::class.java),
            number = record.get("number", Long::class.java),
            title = record.get("title", String::class.java),
            status = IncidentStatus.valueOf(record.get("status", String::class.java)),
            severity = record.get("severity", Int::class.java),
            severityOverridden = record.get("severity_overridden", Boolean::class.java),
            commanderId = record.get("commander_id", UUID::class.java),
            createdBy = record.get("created_by", UUID::class.java),
            openedAt = record.get("opened_at", Timestamp::class.java).toInstant(),
            updatedAt = record.get("updated_at", Timestamp::class.java).toInstant(),
            resolvedAt = record.get("resolved_at", Timestamp::class.java)?.toInstant(),
            closedAt = record.get("closed_at", Timestamp::class.java)?.toInstant(),
        )

    private companion object {
        const val SELECT_INCIDENT =
            "SELECT i.id, i.team_id, i.number, i.title, i.status, i.severity, i.severity_overridden, i.commander_id, i.created_by, " +
                "i.opened_at, i.updated_at, i.resolved_at, i.closed_at FROM incidents i"
    }
}

/** PostgreSQL [TimelineStore]; details are stored as JSONB. */
@Repository
class JooqTimelineStore(
    private val dsl: DSLContext,
) : TimelineStore {
    private val json: JsonMapper = JsonMapper.builder().build()

    override fun append(
        incidentId: UUID,
        entry: NewTimelineEntry,
    ): TimelineEntry {
        val id = UUID.randomUUID()
        // PostgreSQL keeps microseconds: return what list() will read back.
        val occurredAt = entry.occurredAt.truncatedTo(ChronoUnit.MICROS)
        val sequence =
            dsl
                .fetchValue(
                    """
                    INSERT INTO incident_timeline (id, incident_id, type, actor_id, summary, details, occurred_at)
                    VALUES (?, ?, ?, ?, ?, ?::jsonb, ?)
                    RETURNING sequence
                    """.trimIndent(),
                    id,
                    incidentId,
                    entry.type,
                    entry.actorId,
                    entry.summary,
                    json.writeValueAsString(entry.details),
                    Timestamp.from(occurredAt),
                ).let { (it as Number).toLong() }
        return TimelineEntry(id, incidentId, sequence, entry.type, entry.actorId, entry.summary, entry.details, occurredAt)
    }

    override fun list(incidentId: UUID): List<TimelineEntry> =
        dsl
            .fetch(
                """
                SELECT id, incident_id, sequence, type, actor_id, summary, details::text AS details, occurred_at
                FROM incident_timeline WHERE incident_id = ? ORDER BY occurred_at, sequence
                """.trimIndent(),
                incidentId,
            ).map {
                @Suppress("UNCHECKED_CAST")
                TimelineEntry(
                    id = it.get("id", UUID::class.java),
                    incidentId = it.get("incident_id", UUID::class.java),
                    sequence = it.get("sequence", Long::class.java),
                    type = it.get("type", String::class.java),
                    actorId = it.get("actor_id", UUID::class.java),
                    summary = it.get("summary", String::class.java),
                    details = json.readValue(it.get("details", String::class.java), Map::class.java) as Map<String, Any?>,
                    occurredAt = it.get("occurred_at", Timestamp::class.java).toInstant(),
                )
            }
}

/** Runs the block in one database transaction; jOOQ calls inside it join that transaction. */
@Component
class JooqIncidentTransactions(
    private val dsl: DSLContext,
) : IncidentTransactions {
    override fun <T> run(block: () -> T): T = dsl.transactionResult { _ -> block() }
}
