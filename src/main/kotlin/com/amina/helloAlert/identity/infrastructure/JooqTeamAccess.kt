package com.amina.helloAlert.identity.infrastructure

import com.amina.helloAlert.identity.application.TeamAccess
import com.amina.helloAlert.identity.application.TeamMember
import com.amina.helloAlert.identity.application.TeamMembershipSummary
import com.amina.helloAlert.identity.application.TeamRole
import org.jooq.DSLContext
import org.jooq.Record
import org.springframework.stereotype.Repository
import java.util.UUID

@Repository
class JooqTeamAccess(
    private val dsl: DSLContext,
) : TeamAccess {
    override fun roleOf(
        userId: UUID,
        teamId: UUID,
    ): TeamRole? =
        dsl
            .fetchOptional(
                """
                SELECT m.role FROM team_memberships m
                JOIN teams t ON t.id = m.team_id AND t.deleted_at IS NULL
                JOIN users u ON u.id = m.user_id AND u.deleted_at IS NULL
                WHERE m.user_id = ? AND m.team_id = ? AND m.deleted_at IS NULL
                """.trimIndent(),
                userId,
                teamId,
            ).map { TeamRole.valueOf(it.get(0, String::class.java)) }
            .orElse(null)

    override fun teamsOf(userId: UUID): List<TeamMembershipSummary> =
        dsl
            .fetch(
                """
                SELECT t.id, t.name, m.role FROM team_memberships m
                JOIN teams t ON t.id = m.team_id AND t.deleted_at IS NULL
                WHERE m.user_id = ? AND m.deleted_at IS NULL
                ORDER BY LOWER(t.name)
                """.trimIndent(),
                userId,
            ).map {
                TeamMembershipSummary(
                    teamId = it.get(0, UUID::class.java),
                    teamName = it.get(1, String::class.java),
                    role = TeamRole.valueOf(it.get(2, String::class.java)),
                )
            }

    override fun membersOf(teamId: UUID): List<TeamMember> =
        dsl
            .fetch(
                """
                $MEMBER_SELECT
                WHERE m.team_id = ? AND m.deleted_at IS NULL
                ORDER BY LOWER(u.full_name), u.id
                """.trimIndent(),
                teamId,
            ).map(::toMember)

    override fun ownerOf(teamId: UUID): TeamMember? =
        dsl
            .fetchOptional(
                """
                $MEMBER_SELECT
                WHERE m.team_id = ? AND m.role = 'OWNER' AND m.deleted_at IS NULL
                """.trimIndent(),
                teamId,
            ).map(::toMember)
            .orElse(null)

    override fun teamExists(teamId: UUID): Boolean =
        dsl.fetchExists(dsl.selectOne().from("teams").where("id = ? AND deleted_at IS NULL", teamId))

    private fun toMember(record: Record) =
        TeamMember(
            userId = record.get(0, UUID::class.java),
            email = record.get(1, String::class.java),
            fullName = record.get(2, String::class.java),
            role = TeamRole.valueOf(record.get(3, String::class.java)),
        )

    private companion object {
        val MEMBER_SELECT =
            """
            SELECT u.id, u.email, u.full_name, m.role FROM team_memberships m
            JOIN users u ON u.id = m.user_id AND u.deleted_at IS NULL
            JOIN teams t ON t.id = m.team_id AND t.deleted_at IS NULL
            """.trimIndent()
    }
}
