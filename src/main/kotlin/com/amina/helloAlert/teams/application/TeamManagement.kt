package com.amina.helloAlert.teams.application

import com.amina.helloAlert.identity.application.Actor
import com.amina.helloAlert.identity.application.TeamAccess
import com.amina.helloAlert.identity.application.TeamAuthorization
import com.amina.helloAlert.identity.application.TeamMember
import com.amina.helloAlert.identity.application.TeamNotFound
import com.amina.helloAlert.identity.application.TeamRole
import com.amina.helloAlert.identity.application.UserAccountStore
import com.amina.helloAlert.identity.application.UserNotFound
import com.amina.helloAlert.shared.api.Conflict
import com.amina.helloAlert.shared.api.NotFound
import java.time.Clock
import java.time.Instant
import java.util.UUID

data class TeamSummary(
    val id: UUID,
    val name: String,
    val description: String?,
    val createdAt: Instant,
    val owner: TeamMember?,
    val memberCount: Int,
)

/** Persistence port for team listing and membership changes. Only active teams, users and memberships count. */
interface TeamStore {
    /** Active teams ordered by name (case-insensitive). */
    fun listAll(): List<TeamSummary>

    /** Active teams [userId] has an active membership in, ordered by name (case-insensitive). */
    fun listForMember(userId: UUID): List<TeamSummary>

    fun find(teamId: UUID): TeamSummary?

    /** Throws [AlreadyAMember] if [userId] already has an active membership. */
    fun addResponder(
        teamId: UUID,
        userId: UUID,
        at: Instant,
    )

    /** Ends the active membership; false if there is none. */
    fun removeMember(
        teamId: UUID,
        userId: UUID,
        at: Instant,
    ): Boolean

    /** Atomically demotes the current owner to RESPONDER and makes [newOwnerId] OWNER, adding a membership if needed. */
    fun transferOwnership(
        teamId: UUID,
        newOwnerId: UUID,
        at: Instant,
    )
}

data class TeamListItem(
    val team: TeamSummary,
    val myRole: TeamRole?,
)

data class TeamDetail(
    val team: TeamSummary,
    val myRole: TeamRole?,
    val members: List<TeamMember>,
)

class TeamQueries(
    private val store: TeamStore,
    private val teamAccess: TeamAccess,
    private val authorization: TeamAuthorization,
) {
    /** The administrator sees every team; everybody else sees the teams they belong to. */
    fun list(actor: Actor): List<TeamListItem> {
        val roles = teamAccess.teamsOf(actor.userId).associate { it.teamId to it.role }
        val teams = if (actor.isAdmin) store.listAll() else store.listForMember(actor.userId)
        return teams.map { TeamListItem(it, roles[it.id]) }
    }

    fun get(
        actor: Actor,
        teamId: UUID,
    ): TeamDetail {
        authorization.requireMember(actor, teamId)
        val team = store.find(teamId) ?: throw TeamNotFound(teamId)
        return TeamDetail(team, teamAccess.roleOf(actor.userId, teamId), teamAccess.membersOf(teamId))
    }
}

class TeamMembership(
    private val store: TeamStore,
    private val users: UserAccountStore,
    private val teamAccess: TeamAccess,
    private val authorization: TeamAuthorization,
    private val clock: Clock,
) {
    /** The owner (or administrator) adds an existing active user, found by email, as RESPONDER. */
    fun addMember(
        actor: Actor,
        teamId: UUID,
        email: String,
    ): TeamMember {
        authorization.requireOwner(actor, teamId)
        val user = users.findActiveByEmail(email.trim()) ?: throw UserNotFound()
        if (teamAccess.roleOf(user.id, teamId) != null) throw AlreadyAMember()
        store.addResponder(teamId, user.id, clock.instant())
        return TeamMember(user.id, user.email, user.fullName, TeamRole.RESPONDER)
    }

    /** The owner (or administrator) removes a responder. The owner cannot be removed. */
    fun removeMember(
        actor: Actor,
        teamId: UUID,
        userId: UUID,
    ) {
        authorization.requireOwner(actor, teamId)
        when (teamAccess.roleOf(userId, teamId)) {
            null -> throw MemberNotFound()
            TeamRole.OWNER -> throw CannotRemoveOwner()
            TeamRole.RESPONDER -> if (!store.removeMember(teamId, userId, clock.instant())) throw MemberNotFound()
        }
    }

    /** The administrator makes [userId] the owner; the previous owner stays as RESPONDER. */
    fun transferOwnership(
        actor: Actor,
        teamId: UUID,
        userId: UUID,
    ) {
        authorization.requireAdmin(actor)
        if (!teamAccess.teamExists(teamId)) throw TeamNotFound(teamId)
        users.findActive(userId) ?: throw UserNotFound()
        if (teamAccess.roleOf(userId, teamId) == TeamRole.OWNER) return
        store.transferOwnership(teamId, userId, clock.instant())
    }
}

class AlreadyAMember : Conflict("ALREADY_A_MEMBER", "The user is already a member of this team")

class MemberNotFound : NotFound("MEMBER_NOT_FOUND", "The user is not a member of this team")

class CannotRemoveOwner : Conflict("CANNOT_REMOVE_OWNER", "The team owner cannot be removed; transfer ownership first")
