package com.amina.helloAlert.identity.infrastructure

import com.amina.helloAlert.identity.application.UserAccount
import com.amina.helloAlert.identity.application.UserAccountStore
import com.amina.helloAlert.identity.application.UserAlreadyExists
import com.amina.helloAlert.identity.application.UserDirectory
import com.amina.helloAlert.identity.application.UserSearchResult
import com.amina.helloAlert.identity.application.UserSummary
import java.time.Instant
import java.util.Locale
import java.util.UUID

/**
 * In-memory [UserDirectory] and [UserAccountStore] for fast unit tests in any module.
 * Pass the [InMemoryTeamAccess] used by the test so deactivation also ends memberships there.
 */
class InMemoryUsers(
    private val teamAccess: InMemoryTeamAccess? = null,
) : UserDirectory,
    UserAccountStore {
    private data class Stored(
        val account: UserAccount,
        val passwordHash: String,
        val deactivatedAt: Instant? = null,
    )

    private val users = linkedMapOf<UUID, Stored>()

    /** Seeds an active user and returns its id. */
    fun add(
        email: String,
        fullName: String,
        id: UUID = UUID.randomUUID(),
        isAdmin: Boolean = false,
    ): UUID = create(UserAccount(id, email.lowercase(Locale.ROOT), fullName, isAdmin, Instant.EPOCH), "unused").id

    fun passwordHashOf(userId: UUID): String? = synchronized(this) { users[userId]?.passwordHash }

    override fun find(userId: UUID): UserSummary? = findActive(userId)?.toSummary()

    override fun findAll(userIds: Collection<UUID>): List<UserSummary> =
        userIds
            .toSet()
            .mapNotNull(::find)
            .sortedWith(compareBy({ it.fullName.lowercase(Locale.ROOT) }, { it.id }))

    override fun create(
        account: UserAccount,
        passwordHash: String,
    ): UserAccount =
        synchronized(this) {
            if (findActiveByEmail(account.email) != null) throw UserAlreadyExists()
            users[account.id] = Stored(account, passwordHash)
            account
        }

    override fun findActive(userId: UUID): UserAccount? = synchronized(this) { active().firstOrNull { it.id == userId } }

    override fun findActiveByEmail(email: String): UserAccount? =
        synchronized(this) { active().firstOrNull { it.email.equals(email.trim(), ignoreCase = true) } }

    override fun search(
        query: String?,
        offset: Int,
        limit: Int,
    ): UserSearchResult =
        synchronized(this) {
            val matches =
                active()
                    .filter {
                        query == null ||
                            it.fullName.contains(
                                query,
                                ignoreCase = true,
                            ) ||
                            it.email.contains(query, ignoreCase = true)
                    }.sortedWith(compareBy({ it.fullName.lowercase(Locale.ROOT) }, { it.id }))
            UserSearchResult(matches.drop(offset).take(limit), matches.size.toLong())
        }

    override fun updatePasswordHash(
        userId: UUID,
        passwordHash: String,
    ): Boolean =
        synchronized(this) {
            val stored = users[userId]?.takeIf { it.deactivatedAt == null } ?: return false
            users[userId] = stored.copy(passwordHash = passwordHash)
            true
        }

    override fun deactivate(
        userId: UUID,
        at: Instant,
    ): Boolean =
        synchronized(this) {
            val stored = users[userId]?.takeIf { it.deactivatedAt == null } ?: return false
            users[userId] = stored.copy(deactivatedAt = at)
            teamAccess?.let { access -> access.teamsOf(userId).forEach { access.removeMember(it.teamId, userId) } }
            true
        }

    private fun active() = users.values.filter { it.deactivatedAt == null }.map { it.account }

    private fun UserAccount.toSummary() = UserSummary(id, email, fullName)
}
