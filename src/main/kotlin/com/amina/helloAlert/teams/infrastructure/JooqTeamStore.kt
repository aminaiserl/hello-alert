package com.amina.helloAlert.teams.infrastructure

import com.amina.helloAlert.identity.application.TeamMember
import com.amina.helloAlert.identity.application.TeamRole
import com.amina.helloAlert.teams.application.AlreadyAMember
import com.amina.helloAlert.teams.application.TeamStore
import com.amina.helloAlert.teams.application.TeamSummary
import org.jooq.DSLContext
import org.jooq.Record
import org.jooq.impl.DSL
import org.springframework.stereotype.Repository
import java.sql.Timestamp
import java.time.Instant
import java.util.UUID

@Repository
class JooqTeamStore(
    private val dsl: DSLContext,
) : TeamStore {
    override fun listAll(): List<TeamSummary> =
        dsl.fetch("$SELECT_SUMMARY WHERE t.deleted_at IS NULL ORDER BY LOWER(t.name), t.id").map(::toSummary)

    override fun listForMember(userId: UUID): List<TeamSummary> =
        dsl
            .fetch(
                """
                $SELECT_SUMMARY
                WHERE t.deleted_at IS NULL
                  AND EXISTS (SELECT 1 FROM team_memberships mm WHERE mm.team_id = t.id AND mm.user_id = ? AND mm.deleted_at IS NULL)
                ORDER BY LOWER(t.name), t.id
                """.trimIndent(),
                userId,
            ).map(::toSummary)

    override fun find(teamId: UUID): TeamSummary? =
        dsl
            .fetchOptional("$SELECT_SUMMARY WHERE t.id = ? AND t.deleted_at IS NULL", teamId)
            .map(::toSummary)
            .orElse(null)

    override fun addResponder(
        teamId: UUID,
        userId: UUID,
        at: Instant,
    ) {
        try {
            insertMembership(dsl, teamId, userId, TeamRole.RESPONDER, at)
        } catch (exception: RuntimeException) {
            if (exception.mentions("uq_team_memberships_active_member")) throw AlreadyAMember()
            throw exception
        }
    }

    override fun removeMember(
        teamId: UUID,
        userId: UUID,
        at: Instant,
    ): Boolean =
        dsl.execute(
            "UPDATE team_memberships SET deleted_at = ? WHERE team_id = ? AND user_id = ? AND deleted_at IS NULL",
            Timestamp.from(at),
            teamId,
            userId,
        ) > 0

    override fun transferOwnership(
        teamId: UUID,
        newOwnerId: UUID,
        at: Instant,
    ) {
        dsl.transaction { configuration ->
            val tx = DSL.using(configuration)
            // Serialize concurrent membership changes of this team.
            tx.execute("SELECT id FROM teams WHERE id = ? FOR UPDATE", teamId)
            tx.execute(
                "UPDATE team_memberships SET role = 'RESPONDER' WHERE team_id = ? AND role = 'OWNER' AND deleted_at IS NULL",
                teamId,
            )
            val promoted =
                tx.execute(
                    "UPDATE team_memberships SET role = 'OWNER' WHERE team_id = ? AND user_id = ? AND deleted_at IS NULL",
                    teamId,
                    newOwnerId,
                )
            if (promoted == 0) insertMembership(tx, teamId, newOwnerId, TeamRole.OWNER, at)
        }
    }

    private fun insertMembership(
        context: DSLContext,
        teamId: UUID,
        userId: UUID,
        role: TeamRole,
        at: Instant,
    ) {
        context.execute(
            "INSERT INTO team_memberships (id, team_id, user_id, role, created_at) VALUES (?, ?, ?, ?, ?)",
            UUID.randomUUID(),
            teamId,
            userId,
            role.name,
            Timestamp.from(at),
        )
    }

    private fun toSummary(record: Record): TeamSummary {
        val ownerId = record.get(4, UUID::class.java)
        return TeamSummary(
            id = record.get(0, UUID::class.java),
            name = record.get(1, String::class.java),
            description = record.get(2, String::class.java),
            createdAt = record.get(3, Timestamp::class.java).toInstant(),
            owner =
                ownerId?.let {
                    TeamMember(it, record.get(5, String::class.java), record.get(6, String::class.java), TeamRole.OWNER)
                },
            memberCount = record.get(7, Int::class.java),
        )
    }

    private fun Throwable.mentions(constraint: String): Boolean =
        generateSequence(this) { it.cause }.any { it.message?.contains(constraint, ignoreCase = true) == true }

    private companion object {
        val SELECT_SUMMARY =
            """
            SELECT t.id, t.name, t.description, t.created_at, o.id, o.email, o.full_name,
                (SELECT COUNT(*) FROM team_memberships m JOIN users u ON u.id = m.user_id AND u.deleted_at IS NULL
                 WHERE m.team_id = t.id AND m.deleted_at IS NULL)
            FROM teams t
            LEFT JOIN team_memberships om ON om.team_id = t.id AND om.role = 'OWNER' AND om.deleted_at IS NULL
            LEFT JOIN users o ON o.id = om.user_id AND o.deleted_at IS NULL
            """.trimIndent()
    }
}
