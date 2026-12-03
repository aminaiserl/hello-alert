package com.amina.helloAlert.servicecatalog.infrastructure

import com.amina.helloAlert.servicecatalog.application.ServiceInfo
import com.amina.helloAlert.servicecatalog.application.ServiceNameTaken
import com.amina.helloAlert.servicecatalog.application.ServiceStore
import com.amina.helloAlert.servicecatalog.application.ServiceView
import com.amina.helloAlert.servicecatalog.domain.Service
import org.jooq.DSLContext
import org.jooq.Record
import org.springframework.stereotype.Repository
import java.sql.Timestamp
import java.time.Instant
import java.util.Locale
import java.util.UUID

/** PostgreSQL [ServiceStore]. Team names are read from the identity `teams` table (read-only join). */
@Repository
class JooqServices(
    private val dsl: DSLContext,
) : ServiceStore {
    override fun find(serviceId: UUID): ServiceInfo? = get(serviceId)?.toInfo()

    override fun listForTeam(teamId: UUID): List<ServiceInfo> = search(teamId, null).map(ServiceView::toInfo)

    override fun insert(service: Service) {
        translateNameConflict {
            dsl.execute(
                """
                INSERT INTO services (id, name, description, team_id, runbook_url, created_at, updated_at)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                """.trimIndent(),
                service.id,
                service.name,
                service.description,
                service.teamId,
                service.runbookUrl,
                Timestamp.from(service.createdAt),
                Timestamp.from(service.updatedAt),
            )
        }
    }

    override fun update(service: Service): Boolean =
        translateNameConflict {
            dsl.execute(
                """
                UPDATE services SET name = ?, description = ?, team_id = ?, runbook_url = ?, updated_at = ?
                WHERE id = ? AND deleted_at IS NULL
                """.trimIndent(),
                service.name,
                service.description,
                service.teamId,
                service.runbookUrl,
                Timestamp.from(service.updatedAt),
                service.id,
            ) == 1
        }

    override fun get(serviceId: UUID): ServiceView? =
        dsl
            .fetchOptional("$SELECT_VIEW WHERE s.id = ? AND s.deleted_at IS NULL", serviceId)
            .map(::toView)
            .orElse(null)

    override fun archive(
        serviceId: UUID,
        at: Instant,
    ): Boolean = dsl.execute("UPDATE services SET deleted_at = ? WHERE id = ? AND deleted_at IS NULL", Timestamp.from(at), serviceId) == 1

    override fun search(
        teamId: UUID?,
        query: String?,
    ): List<ServiceView> {
        val pattern = query?.let { "%" + escapeLike(it.lowercase(Locale.ROOT)) + "%" }
        return dsl
            .fetch(
                """
                $SELECT_VIEW
                WHERE s.deleted_at IS NULL
                  AND (?::uuid IS NULL OR s.team_id = ?::uuid)
                  AND (?::text IS NULL OR LOWER(s.name) LIKE ? ESCAPE '\' OR LOWER(t.name) LIKE ? ESCAPE '\')
                ORDER BY LOWER(s.name) COLLATE "C", s.id
                """.trimIndent(),
                teamId,
                teamId,
                pattern,
                pattern,
                pattern,
            ).map(::toView)
    }

    private fun toView(record: Record) =
        ServiceView(
            service =
                Service(
                    id = record.get("id", UUID::class.java),
                    name = record.get("name", String::class.java),
                    description = record.get("description", String::class.java),
                    teamId = record.get("team_id", UUID::class.java),
                    runbookUrl = record.get("runbook_url", String::class.java),
                    createdAt = record.get("created_at", Timestamp::class.java).toInstant(),
                    updatedAt = record.get("updated_at", Timestamp::class.java).toInstant(),
                ),
            teamName = record.get("team_name", String::class.java),
        )

    private fun <T> translateNameConflict(block: () -> T): T =
        try {
            block()
        } catch (exception: RuntimeException) {
            if (exception.mentions("uq_services_active_name")) throw ServiceNameTaken()
            throw exception
        }

    private fun escapeLike(value: String) = value.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_")

    private fun Throwable.mentions(constraint: String): Boolean =
        generateSequence(this) { it.cause }.any { it.message?.contains(constraint, ignoreCase = true) == true }

    private companion object {
        val SELECT_VIEW =
            """
            SELECT s.id, s.name, s.description, s.team_id, s.runbook_url, s.created_at, s.updated_at, t.name AS team_name
            FROM services s
            JOIN teams t ON t.id = s.team_id AND t.deleted_at IS NULL
            """.trimIndent()
    }
}
