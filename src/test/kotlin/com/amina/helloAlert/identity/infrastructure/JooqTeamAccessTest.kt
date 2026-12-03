package com.amina.helloAlert.identity.infrastructure

import com.amina.helloAlert.identity.application.TeamAccessContract
import com.amina.helloAlert.identity.application.TeamRole
import com.amina.helloAlert.support.IntegrationTest
import org.jooq.DSLContext
import org.springframework.beans.factory.annotation.Autowired
import java.sql.Timestamp
import java.time.Instant
import java.util.UUID

@IntegrationTest
class JooqTeamAccessTest : TeamAccessContract() {
    @Autowired
    private lateinit var dsl: DSLContext

    @Autowired
    private lateinit var jooqAccess: JooqTeamAccess

    override val access get() = jooqAccess

    override fun givenTeam(name: String): UUID =
        UUID.randomUUID().also {
            dsl.execute("INSERT INTO teams (id, name, created_at) VALUES (?, ?, ?)", it, name, now())
        }

    override fun givenMember(
        teamId: UUID,
        fullName: String,
        role: TeamRole,
    ): UUID {
        val userId = UUID.randomUUID()
        dsl.execute(
            "INSERT INTO users (id, email, full_name, password_hash, created_at) VALUES (?, ?, ?, 'x', ?)",
            userId,
            "$userId@example.com",
            fullName,
            now(),
        )
        addExisting(teamId, userId, role)
        return userId
    }

    override fun addExisting(
        teamId: UUID,
        userId: UUID,
        role: TeamRole,
    ) {
        dsl.execute(
            "INSERT INTO team_memberships (id, team_id, user_id, role, created_at) VALUES (?, ?, ?, ?, ?)",
            UUID.randomUUID(),
            teamId,
            userId,
            role.name,
            now(),
        )
    }

    override fun givenMemberRemoved(
        teamId: UUID,
        userId: UUID,
    ) {
        dsl.execute("UPDATE team_memberships SET deleted_at = ? WHERE team_id = ? AND user_id = ?", now(), teamId, userId)
    }

    private fun now() = Timestamp.from(Instant.now())
}
