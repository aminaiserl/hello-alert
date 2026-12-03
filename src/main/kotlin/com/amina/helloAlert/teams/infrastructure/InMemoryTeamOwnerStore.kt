package com.amina.helloAlert.teams.infrastructure

import com.amina.helloAlert.teams.application.OwnerAlreadyExists
import com.amina.helloAlert.teams.application.OwnerNotFound
import com.amina.helloAlert.teams.application.TeamAlreadyExists
import com.amina.helloAlert.teams.application.TeamOwnerStore
import com.amina.helloAlert.teams.domain.OwnerAccount
import com.amina.helloAlert.teams.domain.Team
import com.amina.helloAlert.teams.domain.TeamWithOwner
import java.time.Instant
import java.util.Locale
import java.util.UUID

class InMemoryTeamOwnerStore : TeamOwnerStore {
    private val lock = Any()
    private val teams = linkedMapOf<UUID, Team>()
    private val users = linkedMapOf<UUID, StoredUser>()

    override fun createAtomically(
        team: Team,
        owner: OwnerAccount,
        passwordHash: String,
    ): TeamWithOwner =
        synchronized(lock) {
            requireUniqueName(team)
            val normalizedEmail = owner.email.lowercase(Locale.ROOT)
            if (users.values.any { it.account.deletedAt == null && it.account.email.lowercase(Locale.ROOT) == normalizedEmail }) {
                throw OwnerAlreadyExists()
            }
            // Validate all constraints before mutating either map, so the operation is atomic.
            teams[team.id] = team.copy(ownerId = owner.id)
            users[owner.id] = StoredUser(owner, passwordHash)
            TeamWithOwner(team, owner)
        }

    override fun createWithExistingOwner(team: Team): TeamWithOwner =
        synchronized(lock) {
            val owner = users[team.ownerId]?.account?.takeIf { it.deletedAt == null } ?: throw OwnerNotFound()
            requireUniqueName(team)
            teams[team.id] = team
            TeamWithOwner(team, owner)
        }

    /** Seeds an existing user (for tests). */
    fun addUser(
        email: String,
        fullName: String,
        deactivated: Boolean = false,
    ): UUID =
        synchronized(lock) {
            val account =
                OwnerAccount(
                    id = UUID.randomUUID(),
                    email = email.lowercase(Locale.ROOT),
                    fullName = fullName,
                    createdAt = Instant.EPOCH,
                    deletedAt = if (deactivated) Instant.EPOCH else null,
                )
            users[account.id] = StoredUser(account, "unused")
            account.id
        }

    fun hasActiveTeamNamed(name: String): Boolean =
        synchronized(lock) { teams.values.any { it.deletedAt == null && it.name.equals(name, ignoreCase = true) } }

    fun hasActiveUserWithEmail(email: String): Boolean =
        synchronized(lock) { users.values.any { it.account.deletedAt == null && it.account.email.equals(email, ignoreCase = true) } }

    fun ownerOf(teamId: UUID): UUID? = synchronized(lock) { teams[teamId]?.ownerId }

    internal fun countTeams(): Int = synchronized(lock) { teams.size }

    internal fun countUsers(): Int = synchronized(lock) { users.size }

    internal fun storedPasswordFor(email: String): String? =
        synchronized(lock) {
            users.values.firstOrNull { it.account.email == email.lowercase(Locale.ROOT) }?.passwordHash
        }

    private fun requireUniqueName(team: Team) {
        val normalizedName = team.name.trim().lowercase(Locale.ROOT)
        if (teams.values.any { it.deletedAt == null && it.name.trim().lowercase(Locale.ROOT) == normalizedName }) {
            throw TeamAlreadyExists()
        }
    }

    private data class StoredUser(
        val account: OwnerAccount,
        val passwordHash: String,
    )
}
