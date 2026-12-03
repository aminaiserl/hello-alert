package com.amina.helloAlert.teams.infrastructure

import com.amina.helloAlert.teams.application.OwnerAlreadyExists
import com.amina.helloAlert.teams.application.TeamAlreadyExists
import com.amina.helloAlert.teams.application.TeamOwnerStore
import com.amina.helloAlert.teams.domain.OwnerAccount
import com.amina.helloAlert.teams.domain.Team
import com.amina.helloAlert.teams.domain.TeamWithOwner
import java.util.Locale

class InMemoryTeamOwnerStore : TeamOwnerStore {
    private val lock = Any()
    private val teams = linkedMapOf<java.util.UUID, Team>()
    private val owners = linkedMapOf<java.util.UUID, StoredOwner>()

    override fun createAtomically(
        team: Team,
        owner: OwnerAccount,
        passwordHash: String,
    ): TeamWithOwner =
        synchronized(lock) {
            val normalizedName = team.name.trim().lowercase(Locale.ROOT)
            if (teams.values.any { it.deletedAt == null && it.name.lowercase(Locale.ROOT) == normalizedName }) {
                throw TeamAlreadyExists()
            }
            val normalizedEmail = owner.email.lowercase(Locale.ROOT)
            if (owners.values.any { it.account.deletedAt == null && it.account.email == normalizedEmail }) {
                throw OwnerAlreadyExists()
            }

            // Validate all constraints before mutating either map, so the operation is atomic.
            teams[team.id] = team
            owners[owner.id] = StoredOwner(owner, passwordHash)
            TeamWithOwner(team, owner)
        }

    internal fun countTeams(): Int = synchronized(lock) { teams.size }

    internal fun countUsers(): Int = synchronized(lock) { owners.size }

    internal fun storedPasswordFor(email: String): String? =
        synchronized(lock) {
            owners.values.firstOrNull { it.account.email == email.lowercase(Locale.ROOT) }?.passwordHash
        }

    private data class StoredOwner(
        val account: OwnerAccount,
        val passwordHash: String,
    )
}
