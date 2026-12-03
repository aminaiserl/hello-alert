package com.amina.helloAlert.teams.application

import com.amina.helloAlert.identity.application.Actor
import com.amina.helloAlert.identity.application.PasswordHasher
import com.amina.helloAlert.identity.application.TeamAuthorization
import com.amina.helloAlert.shared.api.Conflict
import com.amina.helloAlert.shared.api.ValidationFailed
import com.amina.helloAlert.teams.domain.OwnerAccount
import com.amina.helloAlert.teams.domain.Team
import com.amina.helloAlert.teams.domain.TeamWithOwner
import java.time.Clock
import java.util.Locale
import java.util.UUID

data class CreateTeamWithOwnerCommand(
    val name: String,
    val description: String?,
    val owner: OwnerChoice,
)

/** How the owner of a new team is chosen: a new account created inline, or an existing active user. */
sealed interface OwnerChoice

data class NewOwner(
    val email: String,
    val fullName: String,
    val password: String,
) : OwnerChoice {
    override fun toString() = "NewOwner(email=$email, fullName=$fullName)"
}

data class ExistingOwner(
    val userId: UUID,
) : OwnerChoice

interface TeamOwnerStore {
    /** Creates the team, its owner account and the OWNER membership in one transaction. */
    fun createAtomically(
        team: Team,
        owner: OwnerAccount,
        passwordHash: String,
    ): TeamWithOwner

    /** Creates the team with the active user [Team.ownerId] as OWNER. Throws [OwnerNotFound] otherwise. */
    fun createWithExistingOwner(team: Team): TeamWithOwner
}

class CreateTeamWithOwner(
    private val store: TeamOwnerStore,
    private val passwordHasher: PasswordHasher,
    private val authorization: TeamAuthorization,
    private val clock: Clock,
) {
    fun execute(
        actor: Actor,
        command: CreateTeamWithOwnerCommand,
    ): TeamWithOwner {
        authorization.requireAdmin(actor)
        val teamName = command.name.trim()
        if (teamName.isEmpty()) throw InvalidTeamCreation("Team name is required")
        val now = clock.instant()
        val description = command.description?.trim()?.takeIf(String::isNotEmpty)

        return when (val owner = command.owner) {
            is ExistingOwner ->
                store.createWithExistingOwner(Team(UUID.randomUUID(), teamName, description, owner.userId, now))
            is NewOwner -> {
                val email = owner.email.trim().lowercase(Locale.ROOT)
                val fullName = owner.fullName.trim()
                if (!EMAIL_PATTERN.matches(email) || fullName.isEmpty() || owner.password.isBlank()) {
                    throw InvalidTeamCreation("A valid owner email, owner full name, and owner password are required")
                }
                val account = OwnerAccount(id = UUID.randomUUID(), email = email, fullName = fullName, createdAt = now)
                val team = Team(UUID.randomUUID(), teamName, description, account.id, now)
                store.createAtomically(team, account, passwordHasher.hash(owner.password))
            }
        }
    }

    private companion object {
        val EMAIL_PATTERN = Regex("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$")
    }
}

class InvalidTeamCreation(
    message: String,
) : ValidationFailed("INVALID_TEAM_OR_OWNER", message)

class OwnerNotFound : ValidationFailed("OWNER_NOT_FOUND", "The selected owner is not an active user")

class TeamAlreadyExists : Conflict("TEAM_ALREADY_EXISTS", "A team with this name already exists")

class OwnerAlreadyExists : Conflict("OWNER_ALREADY_EXISTS", "An account with this email already exists")
