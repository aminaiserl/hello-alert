package com.amina.helloAlert.teams.infrastructure

import com.amina.helloAlert.teams.application.OwnerAlreadyExists
import com.amina.helloAlert.teams.application.TeamAlreadyExists
import com.amina.helloAlert.teams.application.TeamOwnerStore
import com.amina.helloAlert.teams.domain.OwnerAccount
import com.amina.helloAlert.teams.domain.Team
import com.amina.helloAlert.teams.domain.TeamWithOwner
import org.jooq.DSLContext
import org.jooq.exception.DataAccessException
import org.springframework.stereotype.Repository
import java.sql.Timestamp
import java.util.Locale

@Repository
class JooqTeamOwnerStore(private val dsl: DSLContext) : TeamOwnerStore {
    override fun createAtomically(team: Team, owner: OwnerAccount, passwordHash: String): TeamWithOwner {
        try {
            dsl.transaction { configuration ->
                val transaction = org.jooq.impl.DSL.using(configuration)
                transaction.execute(
                    """INSERT INTO owner_accounts (id, email, full_name, role, password_hash, created_at, deleted_at)
                       VALUES (?, ?, ?, ?, ?, ?, ?)""".trimIndent(),
                    owner.id,
                    owner.email.lowercase(Locale.ROOT),
                    owner.fullName,
                    owner.role,
                    passwordHash,
                    Timestamp.from(owner.createdAt),
                    owner.deletedAt?.let(Timestamp::from),
                )
                transaction.execute(
                    """INSERT INTO teams (id, name, description, owner_id, created_at, deleted_at)
                       VALUES (?, ?, ?, ?, ?, ?)""".trimIndent(),
                    team.id,
                    team.name,
                    team.description,
                    owner.id,
                    Timestamp.from(team.createdAt),
                    team.deletedAt?.let(Timestamp::from),
                )
            }
        } catch (exception: DataAccessException) {
            when {
                exception.hasConstraint("uq_teams_active_name") -> throw TeamAlreadyExists()
                exception.hasConstraint("uq_owner_accounts_active_email") -> throw OwnerAlreadyExists()
                else -> throw exception
            }
        }
        return TeamWithOwner(team, owner)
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
