package com.amina.helloAlert.teams.infrastructure

import com.amina.helloAlert.teams.application.OwnerAlreadyExists
import com.amina.helloAlert.teams.application.OwnerNotFound
import com.amina.helloAlert.teams.application.TeamAlreadyExists
import com.amina.helloAlert.teams.application.TeamOwnerStore
import com.amina.helloAlert.teams.domain.OwnerAccount
import com.amina.helloAlert.teams.domain.Team
import com.amina.helloAlert.teams.domain.TeamWithOwner
import org.jooq.DSLContext
import org.springframework.stereotype.Repository
import java.sql.Timestamp
import java.util.Locale
import java.util.UUID

@Repository
class JooqTeamOwnerStore(
    private val dsl: DSLContext,
) : TeamOwnerStore {
    override fun createAtomically(
        team: Team,
        owner: OwnerAccount,
        passwordHash: String,
    ): TeamWithOwner {
        try {
            dsl.transaction { configuration ->
                val transaction =
                    org.jooq.impl.DSL
                        .using(configuration)
                transaction.execute(
                    """
                    INSERT INTO users (id, email, full_name, password_hash, is_admin, created_at, deleted_at)
                    VALUES (?, ?, ?, ?, FALSE, ?, ?)
                    """.trimIndent(),
                    owner.id,
                    owner.email.lowercase(Locale.ROOT),
                    owner.fullName,
                    passwordHash,
                    Timestamp.from(owner.createdAt),
                    owner.deletedAt?.let(Timestamp::from),
                )
                insertTeamWithOwner(transaction, team, owner.id)
            }
        } catch (exception: RuntimeException) {
            throw translate(exception)
        }
        return TeamWithOwner(team, owner)
    }

    override fun createWithExistingOwner(team: Team): TeamWithOwner =
        try {
            dsl.transactionResult { configuration ->
                val transaction =
                    org.jooq.impl.DSL
                        .using(configuration)
                val owner =
                    transaction
                        .fetchOptional(
                            "SELECT id, email, full_name, created_at FROM users WHERE id = ? AND deleted_at IS NULL FOR SHARE",
                            team.ownerId,
                        ).map {
                            OwnerAccount(
                                id = it.get(0, UUID::class.java),
                                email = it.get(1, String::class.java),
                                fullName = it.get(2, String::class.java),
                                createdAt = it.get(3, Timestamp::class.java).toInstant(),
                            )
                        }.orElseThrow { OwnerNotFound() }
                insertTeamWithOwner(transaction, team, owner.id)
                TeamWithOwner(team, owner)
            }
        } catch (exception: RuntimeException) {
            throw translate(exception)
        }

    private fun insertTeamWithOwner(
        transaction: DSLContext,
        team: Team,
        ownerId: UUID,
    ) {
        transaction.execute(
            """
            INSERT INTO teams (id, name, description, created_at, deleted_at)
            VALUES (?, ?, ?, ?, ?)
            """.trimIndent(),
            team.id,
            team.name,
            team.description,
            Timestamp.from(team.createdAt),
            team.deletedAt?.let(Timestamp::from),
        )
        transaction.execute(
            """
            INSERT INTO team_memberships (id, team_id, user_id, role, created_at)
            VALUES (?, ?, ?, 'OWNER', ?)
            """.trimIndent(),
            UUID.randomUUID(),
            team.id,
            ownerId,
            Timestamp.from(team.createdAt),
        )
    }

    private fun translate(exception: RuntimeException): RuntimeException =
        when {
            exception.hasConstraint("uq_teams_active_name") -> TeamAlreadyExists()
            exception.hasConstraint("uq_users_active_email") -> OwnerAlreadyExists()
            else -> exception
        }

    private fun Throwable.hasConstraint(constraint: String): Boolean {
        var cause: Throwable? = this
        while (cause != null) {
            if (cause.message?.contains(constraint, ignoreCase = true) == true) return true
            cause = cause.cause
        }
        return false
    }
}
