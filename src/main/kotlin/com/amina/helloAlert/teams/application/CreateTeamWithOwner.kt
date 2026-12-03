package com.amina.helloAlert.teams.application

import com.amina.helloAlert.teams.domain.OwnerAccount
import com.amina.helloAlert.teams.domain.Team
import com.amina.helloAlert.teams.domain.TeamWithOwner
import java.time.Clock
import java.time.Instant
import java.util.Locale
import java.util.UUID

data class CreateTeamWithOwnerCommand(
    val name: String,
    val description: String?,
    val ownerEmail: String,
    val ownerFullName: String,
    val ownerPassword: String,
)

fun interface PasswordHasher {
    fun hash(rawPassword: String): String
}

interface TeamOwnerStore {
    fun createAtomically(
        team: Team,
        owner: OwnerAccount,
        passwordHash: String,
    ): TeamWithOwner
}

class CreateTeamWithOwner(
    private val store: TeamOwnerStore,
    private val passwordHasher: PasswordHasher,
    private val clock: Clock = Clock.systemUTC(),
) {
    fun execute(command: CreateTeamWithOwnerCommand): TeamWithOwner {
        val teamName = command.name.trim()
        val email = command.ownerEmail.trim().lowercase(Locale.ROOT)
        val fullName = command.ownerFullName.trim()

        if (teamName.isEmpty() || !EMAIL_PATTERN.matches(email) || fullName.isEmpty() || command.ownerPassword.isBlank()) {
            throw InvalidTeamCreation("Team name, valid owner email, owner full name, and owner password are required")
        }

        val now: Instant = clock.instant()
        val ownerId = UUID.randomUUID()
        val owner =
            OwnerAccount(
                id = ownerId,
                email = email,
                fullName = fullName,
                createdAt = now,
            )
        val team =
            Team(
                id = UUID.randomUUID(),
                name = teamName,
                description = command.description?.trim()?.takeIf(String::isNotEmpty),
                ownerId = ownerId,
                createdAt = now,
            )

        return store.createAtomically(team, owner, passwordHasher.hash(command.ownerPassword))
    }

    private companion object {
        val EMAIL_PATTERN = Regex("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$")
    }
}

open class TeamCreationException(
    message: String,
) : RuntimeException(message)

class InvalidTeamCreation(
    message: String,
) : TeamCreationException(message)

class TeamAlreadyExists : TeamCreationException("A team with this name already exists")

class OwnerAlreadyExists : TeamCreationException("An account with this email already exists")
