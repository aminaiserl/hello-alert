package com.amina.helloAlert.alerts.infrastructure

import com.amina.helloAlert.alerts.application.AlertFilter
import com.amina.helloAlert.alerts.application.AlertStore
import com.amina.helloAlert.alerts.application.AlertTransactions
import com.amina.helloAlert.alerts.application.EscalationQueue
import com.amina.helloAlert.alerts.application.EscalationStep
import com.amina.helloAlert.alerts.domain.Alert
import com.amina.helloAlert.alerts.domain.AlertEvent
import com.amina.helloAlert.alerts.domain.AlertEventType
import com.amina.helloAlert.alerts.domain.AlertStatus
import com.amina.helloAlert.alerts.domain.RoutingState
import com.amina.helloAlert.alerts.domain.RoutingStep
import org.jooq.DSLContext
import org.jooq.Record
import org.springframework.stereotype.Component
import org.springframework.stereotype.Repository
import java.sql.Timestamp
import java.time.Instant
import java.util.UUID

/** PostgreSQL [AlertStore] (tables from `V500__alerts.sql`). */
@Repository
class JooqAlertStore(
    private val dsl: DSLContext,
) : AlertStore {
    override fun insert(alert: Alert) {
        dsl.execute(
            """
            INSERT INTO alerts (id, team_id, team_name, service_id, service_name, title, description, severity, status,
                routing_state, reporter_id, created_at, updated_at, acknowledged_at, acknowledged_by, resolved_at,
                resolved_by, closed_at, closed_by)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
            """.trimIndent(),
            alert.id,
            alert.teamId,
            alert.teamName,
            alert.serviceId,
            alert.serviceName,
            alert.title,
            alert.description,
            alert.severity,
            alert.status.name,
            alert.routingState.name,
            alert.reporterId,
            Timestamp.from(alert.createdAt),
            Timestamp.from(alert.updatedAt),
            alert.acknowledgedAt?.let(Timestamp::from),
            alert.acknowledgedBy,
            alert.resolvedAt?.let(Timestamp::from),
            alert.resolvedBy,
            alert.closedAt?.let(Timestamp::from),
            alert.closedBy,
        )
    }

    override fun get(alertId: UUID): Alert? = dsl.fetchOptional("$SELECT_ALERT WHERE id = ?", alertId).map(::toAlert).orElse(null)

    override fun findAll(alertIds: Collection<UUID>): List<Alert> {
        if (alertIds.isEmpty()) return emptyList()
        return dsl
            .fetch("$SELECT_ALERT WHERE id = ANY(?::uuid[]) ORDER BY created_at, seq", uuidArray(alertIds))
            .map(::toAlert)
    }

    override fun update(
        alert: Alert,
        expected: AlertStatus,
    ): Boolean =
        dsl.execute(
            """
            UPDATE alerts SET severity = ?, status = ?, routing_state = ?, updated_at = ?, acknowledged_at = ?,
                acknowledged_by = ?, resolved_at = ?, resolved_by = ?, closed_at = ?, closed_by = ?
            WHERE id = ? AND status = ?
            """.trimIndent(),
            alert.severity,
            alert.status.name,
            alert.routingState.name,
            Timestamp.from(alert.updatedAt),
            alert.acknowledgedAt?.let(Timestamp::from),
            alert.acknowledgedBy,
            alert.resolvedAt?.let(Timestamp::from),
            alert.resolvedBy,
            alert.closedAt?.let(Timestamp::from),
            alert.closedBy,
            alert.id,
            expected.name,
        ) == 1

    override fun search(
        filter: AlertFilter,
        limit: Int,
    ): List<Alert> =
        dsl
            .fetch(
                """
                $SELECT_ALERT
                WHERE (?::boolean OR team_id = ANY(?::uuid[]) OR reporter_id = ?::uuid)
                  AND (?::uuid IS NULL OR team_id = ?::uuid)
                  AND (?::text IS NULL OR status = ?::text)
                  AND (?::int IS NULL OR severity = ?::int)
                  AND (?::uuid IS NULL OR reporter_id = ?::uuid)
                ORDER BY created_at DESC, seq DESC
                LIMIT ?
                """.trimIndent(),
                filter.teamIds == null,
                uuidArray(filter.teamIds.orEmpty()),
                filter.orReportedBy,
                filter.teamId,
                filter.teamId,
                filter.status?.name,
                filter.status?.name,
                filter.severity,
                filter.severity,
                filter.reportedBy,
                filter.reportedBy,
                limit,
            ).map(::toAlert)

    override fun appendEvent(event: AlertEvent) {
        dsl.execute(
            """
            INSERT INTO alert_events (id, alert_id, type, actor_id, occurred_at, step, recipient_ids, from_severity,
                to_severity, note)
            VALUES (?, ?, ?, ?, ?, ?, ?::uuid[], ?, ?, ?)
            """.trimIndent(),
            event.id,
            event.alertId,
            event.type.name,
            event.actorId,
            Timestamp.from(event.occurredAt),
            event.step?.name,
            uuidArray(event.recipientIds),
            event.fromSeverity,
            event.toSeverity,
            event.note,
        )
    }

    override fun events(alertId: UUID): List<AlertEvent> =
        dsl
            .fetch(
                """
                SELECT id, alert_id, type, actor_id, occurred_at, step, array_to_string(recipient_ids, ',') AS recipient_ids,
                       from_severity, to_severity, note
                FROM alert_events WHERE alert_id = ? ORDER BY seq
                """.trimIndent(),
                alertId,
            ).map {
                AlertEvent(
                    id = it.get("id", UUID::class.java),
                    alertId = it.get("alert_id", UUID::class.java),
                    type = AlertEventType.valueOf(it.get("type", String::class.java)),
                    actorId = it.get("actor_id", UUID::class.java),
                    occurredAt = it.get("occurred_at", Timestamp::class.java).toInstant(),
                    step = it.get("step", String::class.java)?.let(RoutingStep::valueOf),
                    recipientIds = uuidList(it.get("recipient_ids", String::class.java)),
                    fromSeverity = it.get("from_severity", Int::class.javaObjectType),
                    toSeverity = it.get("to_severity", Int::class.javaObjectType),
                    note = it.get("note", String::class.java),
                )
            }

    private fun toAlert(record: Record) =
        Alert(
            id = record.get("id", UUID::class.java),
            teamId = record.get("team_id", UUID::class.java),
            teamName = record.get("team_name", String::class.java),
            serviceId = record.get("service_id", UUID::class.java),
            serviceName = record.get("service_name", String::class.java),
            title = record.get("title", String::class.java),
            description = record.get("description", String::class.java),
            severity = record.get("severity", Int::class.java),
            status = AlertStatus.valueOf(record.get("status", String::class.java)),
            routingState = RoutingState.valueOf(record.get("routing_state", String::class.java)),
            reporterId = record.get("reporter_id", UUID::class.java),
            createdAt = record.instant("created_at")!!,
            updatedAt = record.instant("updated_at")!!,
            acknowledgedAt = record.instant("acknowledged_at"),
            acknowledgedBy = record.get("acknowledged_by", UUID::class.java),
            resolvedAt = record.instant("resolved_at"),
            resolvedBy = record.get("resolved_by", UUID::class.java),
            closedAt = record.instant("closed_at"),
            closedBy = record.get("closed_by", UUID::class.java),
        )

    private companion object {
        const val SELECT_ALERT =
            "SELECT id, team_id, team_name, service_id, service_name, title, description, severity, status, routing_state, " +
                "reporter_id, created_at, updated_at, acknowledged_at, acknowledged_by, resolved_at, resolved_by, closed_at, " +
                "closed_by FROM alerts"
    }
}

/** PostgreSQL [EscalationQueue]: a step is claimed with `FOR UPDATE SKIP LOCKED`, so several instances can poll. */
@Repository
class JooqEscalationQueue(
    private val dsl: DSLContext,
) : EscalationQueue {
    override fun schedule(step: EscalationStep) {
        dsl.execute(
            "INSERT INTO alert_escalation_steps (id, alert_id, kind, target_user_id, due_at) VALUES (?, ?, ?, ?, ?)",
            step.id,
            step.alertId,
            step.kind.name,
            step.targetUserId,
            Timestamp.from(step.dueAt),
        )
    }

    override fun cancel(alertId: UUID): Int = dsl.execute("DELETE FROM alert_escalation_steps WHERE alert_id = ?", alertId)

    override fun pending(alertId: UUID): List<EscalationStep> =
        dsl.fetch("$SELECT_STEP WHERE alert_id = ? AND failed_at IS NULL ORDER BY due_at, id", alertId).map(::toStep)

    override fun claimNextDue(now: Instant): EscalationStep? =
        dsl
            .fetch(
                "$SELECT_STEP WHERE failed_at IS NULL AND due_at <= ? ORDER BY due_at, id LIMIT 1 FOR UPDATE SKIP LOCKED",
                Timestamp.from(now),
            ).map(::toStep)
            .firstOrNull()

    override fun remove(stepId: UUID) {
        dsl.execute("DELETE FROM alert_escalation_steps WHERE id = ?", stepId)
    }

    override fun recordFailure(
        stepId: UUID,
        retryAt: Instant?,
    ) {
        if (retryAt == null) {
            dsl.execute("UPDATE alert_escalation_steps SET attempts = attempts + 1, failed_at = now() WHERE id = ?", stepId)
        } else {
            dsl.execute(
                "UPDATE alert_escalation_steps SET attempts = attempts + 1, due_at = ? WHERE id = ?",
                Timestamp.from(retryAt),
                stepId,
            )
        }
    }

    private fun toStep(record: Record) =
        EscalationStep(
            id = record.get("id", UUID::class.java),
            alertId = record.get("alert_id", UUID::class.java),
            kind = RoutingStep.valueOf(record.get("kind", String::class.java)),
            targetUserId = record.get("target_user_id", UUID::class.java),
            dueAt = record.instant("due_at")!!,
            attempts = record.get("attempts", Int::class.java),
        )

    private companion object {
        const val SELECT_STEP = "SELECT id, alert_id, kind, target_user_id, due_at, attempts FROM alert_escalation_steps"
    }
}

/** Runs the block in one database transaction; jOOQ calls inside it join that transaction. */
@Component
class JooqAlertTransactions(
    private val dsl: DSLContext,
) : AlertTransactions {
    override fun <T> run(block: () -> T): T = dsl.transactionResult { _ -> block() }
}

private fun Record.instant(field: String): Instant? = get(field, Timestamp::class.java)?.toInstant()

internal fun uuidArray(ids: Collection<UUID>): String = ids.joinToString(",", "{", "}")

internal fun uuidList(csv: String?): List<UUID> =
    csv
        ?.split(',')
        ?.filter(String::isNotEmpty)
        ?.map(UUID::fromString)
        .orEmpty()
