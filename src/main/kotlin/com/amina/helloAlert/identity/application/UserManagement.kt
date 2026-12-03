package com.amina.helloAlert.identity.application

import com.amina.helloAlert.shared.api.Conflict
import com.amina.helloAlert.shared.api.NotFound
import com.amina.helloAlert.shared.api.ValidationFailed
import java.time.Clock
import java.time.Instant
import java.util.Locale
import java.util.UUID

data class UserAccount(
    val id: UUID,
    val email: String,
    val fullName: String,
    val isAdmin: Boolean,
    val createdAt: Instant,
)

data class UserSearchResult(
    val items: List<UserAccount>,
    val total: Long,
)

/** Persistence port for local user accounts. Only active (non-deactivated) accounts are visible. */
interface UserAccountStore {
    /** Throws [UserAlreadyExists] when an active account already uses the email (case-insensitively). */
    fun create(
        account: UserAccount,
        passwordHash: String,
    ): UserAccount

    fun findActive(userId: UUID): UserAccount?

    fun findActiveByEmail(email: String): UserAccount?

    /** Active accounts whose name or email contains [query] (case-insensitive), ordered by full name. */
    fun search(
        query: String?,
        offset: Int,
        limit: Int,
    ): UserSearchResult

    /** False if no active account has [userId]. */
    fun updatePasswordHash(
        userId: UUID,
        passwordHash: String,
    ): Boolean

    /** Soft-deletes the account and ends its team memberships atomically. False if no active account has [userId]. */
    fun deactivate(
        userId: UUID,
        at: Instant,
    ): Boolean
}

data class CreateUserCommand(
    val email: String,
    val fullName: String,
    val initialPassword: String,
) {
    override fun toString() = "CreateUserCommand(email=$email, fullName=$fullName)"
}

data class UserPage(
    val items: List<UserAccount>,
    val page: Int,
    val size: Int,
    val total: Long,
)

/** Administrator use cases for local user accounts. */
class UserManagement(
    private val store: UserAccountStore,
    private val passwordHasher: PasswordHasher,
    private val authorization: TeamAuthorization,
    private val teamAccess: TeamAccess,
    private val clock: Clock,
) {
    fun create(
        actor: Actor,
        command: CreateUserCommand,
    ): UserAccount {
        authorization.requireAdmin(actor)
        val email = EmailAddress.normalize(command.email)
        val fullName = command.fullName.trim()
        if (email == null || fullName.isEmpty() || command.initialPassword.isBlank()) {
            throw InvalidUser("A valid email, a full name and an initial password are required")
        }
        val account = UserAccount(UUID.randomUUID(), email, fullName, isAdmin = false, createdAt = clock.instant())
        return store.create(account, passwordHasher.hash(command.initialPassword))
    }

    fun list(
        actor: Actor,
        query: String?,
        page: Int,
        size: Int,
    ): UserPage {
        authorization.requireAdmin(actor)
        if (page < 0 || size !in 1..MAX_PAGE_SIZE) throw InvalidPage()
        val result = store.search(query?.trim()?.takeIf(String::isNotEmpty), offset = page * size, limit = size)
        return UserPage(result.items, page, size, result.total)
    }

    fun resetPassword(
        actor: Actor,
        userId: UUID,
        newPassword: String,
    ) {
        authorization.requireAdmin(actor)
        if (newPassword.isBlank()) throw InvalidPassword()
        if (!store.updatePasswordHash(userId, passwordHasher.hash(newPassword))) throw UserNotFound()
    }

    fun deactivate(
        actor: Actor,
        userId: UUID,
    ) {
        authorization.requireAdmin(actor)
        val account = store.findActive(userId) ?: throw UserNotFound()
        if (account.isAdmin) throw CannotDeactivateAdministrator()
        if (teamAccess.teamsOf(userId).any { it.role == TeamRole.OWNER }) throw UserOwnsTeams()
        if (!store.deactivate(userId, clock.instant())) throw UserNotFound()
    }

    companion object {
        const val MAX_PAGE_SIZE = 100
    }
}

object EmailAddress {
    private val PATTERN = Regex("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$")

    /** Trimmed, lower-cased email, or null if it does not look like an email address. */
    fun normalize(raw: String): String? = raw.trim().lowercase(Locale.ROOT).takeIf(PATTERN::matches)
}

class InvalidUser(
    message: String,
) : ValidationFailed("INVALID_USER", message)

class InvalidPassword : ValidationFailed("INVALID_PASSWORD", "A non-blank password is required")

class InvalidPage : ValidationFailed("INVALID_PAGE", "page must be >= 0 and size between 1 and ${UserManagement.MAX_PAGE_SIZE}")

class UserAlreadyExists : Conflict("USER_ALREADY_EXISTS", "An account with this email already exists")

class UserNotFound : NotFound("USER_NOT_FOUND", "No active user was found")

class CannotDeactivateAdministrator : Conflict("CANNOT_DEACTIVATE_ADMINISTRATOR", "The instance administrator cannot be deactivated")

class UserOwnsTeams : Conflict("USER_OWNS_TEAMS", "Transfer ownership of the user's teams before deactivating them")
