package com.amina.helloAlert.teams.infrastructure

import com.amina.helloAlert.identity.application.TeamAccess
import com.amina.helloAlert.identity.application.TeamRole
import com.amina.helloAlert.support.IntegrationTest
import com.amina.helloAlert.teams.application.TeamStoreContract
import org.jooq.DSLContext
import org.springframework.beans.factory.annotation.Autowired
import java.sql.Timestamp
import java.time.Instant
import java.util.UUID

@IntegrationTest
class JooqTeamStoreTest : TeamStoreContract() {
    @Autowired
    private lateinit var dsl: DSLContext

    @Autowired
    private lateinit var jooqStore: JooqTeamStore

    @Autowired
    private lateinit var teamAccess: TeamAccess

    override val store get() = jooqStore
    override val access get() = teamAccess

    override fun givenTeam(
        name: String,
        description: String?,
    ): UUID =
        UUID.randomUUID().also {
            dsl.execute("INSERT INTO teams (id, name, description, created_at) VALUES (?, ?, ?, ?)", it, name, description, now())
        }

    override fun givenUser(fullName: String): UUID =
        UUID.randomUUID().also {
            dsl.execute(
                "INSERT INTO users (id, email, full_name, password_hash, created_at) VALUES (?, ?, ?, 'x', ?)",
                it,
                "$it@example.com",
                fullName,
                now(),
            )
        }

    override fun givenMember(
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

    private fun now() = Timestamp.from(Instant.now())
}
