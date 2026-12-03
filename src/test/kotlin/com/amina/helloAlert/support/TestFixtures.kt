package com.amina.helloAlert.support

import com.amina.helloAlert.identity.application.TeamRole
import org.jooq.DSLContext
import org.springframework.security.crypto.password.PasswordEncoder
import org.springframework.stereotype.Component
import java.sql.Timestamp
import java.time.Instant
import java.util.UUID

/**
 * Seeds identity data directly in PostgreSQL for integration tests of any module.
 * Registered as a bean through [IntegrationTest]; autowire it into the test class.
 * Use unique names/emails per test (tests share one database).
 */
@Component
class TestFixtures(
    private val dsl: DSLContext,
    private val passwordEncoder: PasswordEncoder,
) {
    data class SeededUser(
        val id: UUID,
        val email: String,
        val credentials: Credentials,
    )

    fun user(
        fullName: String = "Test User",
        email: String = "${UUID.randomUUID()}@example.com",
        password: String = "password",
        admin: Boolean = false,
    ): SeededUser {
        val id = UUID.randomUUID()
        dsl.execute(
            "INSERT INTO users (id, email, full_name, password_hash, is_admin, created_at) VALUES (?, ?, ?, ?, ?, ?)",
            id,
            email.lowercase(),
            fullName,
            passwordEncoder.encode(password),
            admin,
            Timestamp.from(Instant.now()),
        )
        return SeededUser(id, email.lowercase(), Credentials(email.lowercase(), password))
    }

    /** Creates a team whose owner is [owner] (a new user if omitted). */
    fun team(
        name: String = "Team ${UUID.randomUUID()}",
        owner: SeededUser = user(fullName = "Owner of $name"),
    ): UUID {
        val id = UUID.randomUUID()
        dsl.execute("INSERT INTO teams (id, name, created_at) VALUES (?, ?, ?)", id, name, Timestamp.from(Instant.now()))
        member(id, owner, TeamRole.OWNER)
        return id
    }

    fun member(
        teamId: UUID,
        user: SeededUser,
        role: TeamRole = TeamRole.RESPONDER,
    ) {
        dsl.execute(
            "INSERT INTO team_memberships (id, team_id, user_id, role, created_at) VALUES (?, ?, ?, ?, ?)",
            UUID.randomUUID(),
            teamId,
            user.id,
            role.name,
            Timestamp.from(Instant.now()),
        )
    }
}
