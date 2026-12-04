package com.amina.helloAlert.oncall.infrastructure

import com.amina.helloAlert.oncall.application.OnCallOverride
import com.amina.helloAlert.oncall.application.OnCallStore
import com.amina.helloAlert.oncall.application.TeamOnCallSettings
import com.amina.helloAlert.oncall.domain.Rotation
import org.jooq.DSLContext
import org.jooq.Record
import org.springframework.stereotype.Repository
import java.sql.Timestamp
import java.time.DayOfWeek
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.util.UUID

/** PostgreSQL [OnCallStore] (tables from `V300__oncall_schedules.sql`). */
@Repository
class JooqOnCallStore(
    private val dsl: DSLContext,
) : OnCallStore {
    override fun settings(teamId: UUID): TeamOnCallSettings? =
        dsl
            .fetchOptional(
                "SELECT timezone, handoff_day, handoff_time, ack_timeout_minutes FROM oncall_settings WHERE team_id = ?",
                teamId,
            ).map {
                TeamOnCallSettings(
                    timezone = ZoneId.of(it.get("timezone", String::class.java)),
                    handoffDay = DayOfWeek.valueOf(it.get("handoff_day", String::class.java)),
                    handoffTime = it.get("handoff_time", LocalTime::class.java),
                    ackTimeout = Duration.ofMinutes(it.get("ack_timeout_minutes", Int::class.java).toLong()),
                )
            }.orElse(null)

    override fun saveSettings(
        teamId: UUID,
        settings: TeamOnCallSettings,
        at: Instant,
    ) {
        dsl.execute(
            """
            INSERT INTO oncall_settings (team_id, timezone, handoff_day, handoff_time, ack_timeout_minutes, updated_at)
            VALUES (?, ?, ?, ?, ?, ?)
            ON CONFLICT (team_id) DO UPDATE SET
                timezone = EXCLUDED.timezone,
                handoff_day = EXCLUDED.handoff_day,
                handoff_time = EXCLUDED.handoff_time,
                ack_timeout_minutes = EXCLUDED.ack_timeout_minutes,
                updated_at = EXCLUDED.updated_at
            """.trimIndent(),
            teamId,
            settings.timezone.id,
            settings.handoffDay.name,
            settings.handoffTime,
            settings.ackTimeout.toMinutes().toInt(),
            Timestamp.from(at),
        )
    }

    override fun rotation(teamId: UUID): Rotation? {
        val startDate =
            dsl
                .fetchOptional("SELECT start_date FROM oncall_rotations WHERE team_id = ?", teamId)
                .map { it.get("start_date", LocalDate::class.java) }
                .orElse(null) ?: return null
        val userIds =
            dsl
                .fetch("SELECT user_id FROM oncall_rotation_members WHERE team_id = ? ORDER BY position", teamId)
                .map { it.get("user_id", UUID::class.java) }
        return Rotation(userIds, startDate)
    }

    override fun saveRotation(
        teamId: UUID,
        rotation: Rotation,
        at: Instant,
    ) {
        dsl.transaction { configuration ->
            val tx = configuration.dsl()
            tx.execute(
                """
                INSERT INTO oncall_rotations (team_id, start_date, updated_at) VALUES (?, ?, ?)
                ON CONFLICT (team_id) DO UPDATE SET start_date = EXCLUDED.start_date, updated_at = EXCLUDED.updated_at
                """.trimIndent(),
                teamId,
                rotation.startDate,
                Timestamp.from(at),
            )
            tx.execute("DELETE FROM oncall_rotation_members WHERE team_id = ?", teamId)
            rotation.userIds.forEachIndexed { position, userId ->
                tx.execute(
                    "INSERT INTO oncall_rotation_members (team_id, position, user_id) VALUES (?, ?, ?)",
                    teamId,
                    position,
                    userId,
                )
            }
        }
    }

    override fun insertOverride(override: OnCallOverride) {
        dsl.execute(
            """
            INSERT INTO oncall_overrides (id, team_id, user_id, starts_at, ends_at, created_by, created_at)
            VALUES (?, ?, ?, ?, ?, ?, ?)
            """.trimIndent(),
            override.id,
            override.teamId,
            override.userId,
            Timestamp.from(override.startsAt),
            Timestamp.from(override.endsAt),
            override.createdBy,
            Timestamp.from(override.createdAt),
        )
    }

    override fun findOverride(
        teamId: UUID,
        overrideId: UUID,
    ): OnCallOverride? =
        dsl
            .fetchOptional("$SELECT_OVERRIDE WHERE team_id = ? AND id = ? AND deleted_at IS NULL", teamId, overrideId)
            .map(::toOverride)
            .orElse(null)

    override fun deleteOverride(
        teamId: UUID,
        overrideId: UUID,
        at: Instant,
    ): Boolean =
        dsl.execute(
            "UPDATE oncall_overrides SET deleted_at = ? WHERE team_id = ? AND id = ? AND deleted_at IS NULL",
            Timestamp.from(at),
            teamId,
            overrideId,
        ) == 1

    override fun overrides(
        teamId: UUID,
        from: Instant,
        to: Instant,
    ): List<OnCallOverride> =
        dsl
            .fetch(
                """
                $SELECT_OVERRIDE
                WHERE team_id = ? AND deleted_at IS NULL AND starts_at < ? AND ends_at > ?
                ORDER BY created_at, seq
                """.trimIndent(),
                teamId,
                Timestamp.from(to),
                Timestamp.from(from),
            ).map(::toOverride)

    private fun toOverride(record: Record) =
        OnCallOverride(
            id = record.get("id", UUID::class.java),
            teamId = record.get("team_id", UUID::class.java),
            userId = record.get("user_id", UUID::class.java),
            startsAt = record.get("starts_at", Timestamp::class.java).toInstant(),
            endsAt = record.get("ends_at", Timestamp::class.java).toInstant(),
            createdBy = record.get("created_by", UUID::class.java),
            createdAt = record.get("created_at", Timestamp::class.java).toInstant(),
        )

    private companion object {
        const val SELECT_OVERRIDE = "SELECT id, team_id, user_id, starts_at, ends_at, created_by, created_at FROM oncall_overrides"
    }
}
