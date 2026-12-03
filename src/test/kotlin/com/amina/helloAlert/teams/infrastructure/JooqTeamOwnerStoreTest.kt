package com.amina.helloAlert.teams.infrastructure

import com.amina.helloAlert.support.IntegrationTest
import com.amina.helloAlert.teams.application.TeamOwnerStoreContract
import org.jooq.DSLContext
import org.springframework.beans.factory.annotation.Autowired
import java.sql.Timestamp
import java.time.Instant
import java.util.UUID

@IntegrationTest
class JooqTeamOwnerStoreTest : TeamOwnerStoreContract() {
    @Autowired
    private lateinit var dsl: DSLContext

    @Autowired
    private lateinit var jooqStore: JooqTeamOwnerStore

    override val store get() = jooqStore

    override fun givenUser(
        email: String,
        fullName: String,
    ): UUID = insertUser(email, fullName, deletedAt = null)

    override fun givenDeactivatedUser(email: String): UUID = insertUser(email, "Gone User", deletedAt = now())

    override fun activeTeamNamed(name: String): Boolean =
        dsl.fetchExists(dsl.selectOne().from("teams").where("LOWER(name) = LOWER(?) AND deleted_at IS NULL", name))

    override fun activeUserWithEmail(email: String): Boolean =
        dsl.fetchExists(dsl.selectOne().from("users").where("LOWER(email) = LOWER(?) AND deleted_at IS NULL", email))

    override fun ownerOf(teamId: UUID): UUID? =
        dsl
            .fetchOptional(
                "SELECT user_id FROM team_memberships WHERE team_id = ? AND role = 'OWNER' AND deleted_at IS NULL",
                teamId,
            ).map { it.get(0, UUID::class.java) }
            .orElse(null)

    private fun insertUser(
        email: String,
        fullName: String,
        deletedAt: Timestamp?,
    ): UUID =
        UUID.randomUUID().also {
            dsl.execute(
                "INSERT INTO users (id, email, full_name, password_hash, created_at, deleted_at) VALUES (?, ?, ?, 'x', ?, ?)",
                it,
                email,
                fullName,
                now(),
                deletedAt,
            )
        }

    private fun now() = Timestamp.from(Instant.now())
}
