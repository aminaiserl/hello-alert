package com.amina.helloAlert.identity.infrastructure

import com.amina.helloAlert.identity.application.UserAccount
import com.amina.helloAlert.identity.application.UserAccountStore
import com.amina.helloAlert.identity.application.UserAlreadyExists
import com.amina.helloAlert.identity.application.UserDirectory
import com.amina.helloAlert.identity.application.UserSearchResult
import com.amina.helloAlert.identity.application.UserSummary
import org.jooq.DSLContext
import org.jooq.Record
import org.jooq.impl.DSL
import org.springframework.stereotype.Repository
import java.sql.Timestamp
import java.time.Instant
import java.util.Locale
import java.util.UUID

@Repository
class JooqUsers(
    private val dsl: DSLContext,
) : UserDirectory,
    UserAccountStore {
    override fun find(userId: UUID): UserSummary? = findActive(userId)?.let { UserSummary(it.id, it.email, it.fullName) }

    override fun findAll(userIds: Collection<UUID>): List<UserSummary> {
        val ids = userIds.toSet()
        if (ids.isEmpty()) return emptyList()
        val placeholders = ids.joinToString(", ") { "?" }
        return dsl
            .fetch(
                "$SELECT_ACCOUNT WHERE id IN ($placeholders) AND deleted_at IS NULL ORDER BY LOWER(full_name), id",
                *ids.toTypedArray(),
            ).map(::toAccount)
            .map { UserSummary(it.id, it.email, it.fullName) }
    }

    override fun create(
        account: UserAccount,
        passwordHash: String,
    ): UserAccount {
        try {
            dsl.execute(
                "INSERT INTO users (id, email, full_name, password_hash, is_admin, created_at) VALUES (?, ?, ?, ?, ?, ?)",
                account.id,
                account.email.lowercase(Locale.ROOT),
                account.fullName,
                passwordHash,
                account.isAdmin,
                Timestamp.from(account.createdAt),
            )
        } catch (exception: RuntimeException) {
            if (exception.mentions("uq_users_active_email")) throw UserAlreadyExists()
            throw exception
        }
        return account
    }

    override fun findActive(userId: UUID): UserAccount? =
        dsl
            .fetchOptional("$SELECT_ACCOUNT WHERE id = ? AND deleted_at IS NULL", userId)
            .map(::toAccount)
            .orElse(null)

    override fun findActiveByEmail(email: String): UserAccount? =
        dsl
            .fetchOptional("$SELECT_ACCOUNT WHERE LOWER(email) = ? AND deleted_at IS NULL", email.trim().lowercase(Locale.ROOT))
            .map(::toAccount)
            .orElse(null)

    override fun search(
        query: String?,
        offset: Int,
        limit: Int,
    ): UserSearchResult {
        val pattern = query?.let { "%" + escapeLike(it.lowercase(Locale.ROOT)) + "%" }
        val filter = "deleted_at IS NULL AND (?::text IS NULL OR LOWER(full_name) LIKE ? ESCAPE '\\' OR LOWER(email) LIKE ? ESCAPE '\\')"
        val total = dsl.fetchValue("SELECT COUNT(*) FROM users WHERE $filter", pattern, pattern, pattern) as Number
        val items =
            dsl
                .fetch(
                    "$SELECT_ACCOUNT WHERE $filter ORDER BY LOWER(full_name), id OFFSET ? LIMIT ?",
                    pattern,
                    pattern,
                    pattern,
                    offset,
                    limit,
                ).map(::toAccount)
        return UserSearchResult(items, total.toLong())
    }

    override fun updatePasswordHash(
        userId: UUID,
        passwordHash: String,
    ): Boolean = dsl.execute("UPDATE users SET password_hash = ? WHERE id = ? AND deleted_at IS NULL", passwordHash, userId) == 1

    override fun deactivate(
        userId: UUID,
        at: Instant,
    ): Boolean =
        dsl.transactionResult { configuration ->
            val tx = DSL.using(configuration)
            val timestamp = Timestamp.from(at)
            val updated = tx.execute("UPDATE users SET deleted_at = ? WHERE id = ? AND deleted_at IS NULL", timestamp, userId)
            if (updated == 1) {
                tx.execute("UPDATE team_memberships SET deleted_at = ? WHERE user_id = ? AND deleted_at IS NULL", timestamp, userId)
            }
            updated == 1
        }

    private fun toAccount(record: Record) =
        UserAccount(
            id = record.get(0, UUID::class.java),
            email = record.get(1, String::class.java),
            fullName = record.get(2, String::class.java),
            isAdmin = record.get(3, Boolean::class.java),
            createdAt = record.get(4, Timestamp::class.java).toInstant(),
        )

    private fun escapeLike(value: String) = value.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_")

    private fun Throwable.mentions(constraint: String): Boolean =
        generateSequence(this) { it.cause }.any { it.message?.contains(constraint, ignoreCase = true) == true }

    private companion object {
        const val SELECT_ACCOUNT = "SELECT id, email, full_name, is_admin, created_at FROM users"
    }
}
