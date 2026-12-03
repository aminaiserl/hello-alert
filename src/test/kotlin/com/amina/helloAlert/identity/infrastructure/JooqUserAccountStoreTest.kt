package com.amina.helloAlert.identity.infrastructure

import com.amina.helloAlert.identity.application.TeamAccess
import com.amina.helloAlert.identity.application.UserAccountStoreContract
import com.amina.helloAlert.support.IntegrationTest
import org.jooq.DSLContext
import org.springframework.beans.factory.annotation.Autowired
import java.sql.Timestamp
import java.time.Instant
import java.util.UUID

@IntegrationTest
class JooqUserAccountStoreTest : UserAccountStoreContract() {
    @Autowired
    private lateinit var dsl: DSLContext

    @Autowired
    private lateinit var users: JooqUsers

    @Autowired
    private lateinit var jooqTeamAccess: TeamAccess

    override val store get() = users
    override val teamAccess get() = jooqTeamAccess

    override fun givenResponderIn(userId: UUID): UUID {
        val teamId = UUID.randomUUID()
        val now = Timestamp.from(Instant.now())
        dsl.execute("INSERT INTO teams (id, name, created_at) VALUES (?, ?, ?)", teamId, "Users $teamId", now)
        dsl.execute(
            "INSERT INTO team_memberships (id, team_id, user_id, role, created_at) VALUES (?, ?, ?, 'RESPONDER', ?)",
            UUID.randomUUID(),
            teamId,
            userId,
            now,
        )
        return teamId
    }

    override fun passwordHashOf(userId: UUID): String? =
        dsl
            .fetchOptional("SELECT password_hash FROM users WHERE id = ?", userId)
            .map { it.get(0, String::class.java) }
            .orElse(null)
}
