package com.amina.helloAlert.identity.application

import com.amina.helloAlert.shared.api.Forbidden
import com.amina.helloAlert.shared.api.NotFound
import java.util.UUID

enum class TeamRole { OWNER, RESPONDER }

data class TeamMember(
    val userId: UUID,
    val email: String,
    val fullName: String,
    val role: TeamRole,
)

data class TeamMembershipSummary(
    val teamId: UUID,
    val teamName: String,
    val role: TeamRole,
)

/**
 * Public, read-only identity API used by every other module for team-scoped authorization
 * and for routing (who is in a team, who owns it). Only active (non-deleted) records are visible.
 */
interface TeamAccess {
    fun roleOf(
        userId: UUID,
        teamId: UUID,
    ): TeamRole?

    fun teamsOf(userId: UUID): List<TeamMembershipSummary>

    /** Active members ordered by full name. Empty if the team does not exist. */
    fun membersOf(teamId: UUID): List<TeamMember>

    fun ownerOf(teamId: UUID): TeamMember?

    fun teamExists(teamId: UUID): Boolean
}

class TeamNotFound(
    teamId: UUID,
) : NotFound("TEAM_NOT_FOUND", "Team $teamId was not found")

class NotATeamMember : Forbidden("NOT_A_TEAM_MEMBER", "You are not a member of this team")

class NotATeamOwner : Forbidden("NOT_A_TEAM_OWNER", "Only the team owner can perform this operation")

class AdministratorRequired : Forbidden("ADMIN_REQUIRED", "Only the instance administrator can perform this operation")

/**
 * Authorization rules shared by all modules. The instance administrator may act on every team.
 * Call these from application use cases (not only controllers).
 */
class TeamAuthorization(
    private val teamAccess: TeamAccess,
) {
    fun requireAdmin(actor: Actor) {
        if (!actor.isAdmin) throw AdministratorRequired()
    }

    /** Any active member (owner or responder) or the administrator. */
    fun requireMember(
        actor: Actor,
        teamId: UUID,
    ) {
        requireTeam(teamId)
        if (actor.isAdmin) return
        teamAccess.roleOf(actor.userId, teamId) ?: throw NotATeamMember()
    }

    /** The team owner or the administrator. */
    fun requireOwner(
        actor: Actor,
        teamId: UUID,
    ) {
        requireTeam(teamId)
        if (actor.isAdmin) return
        if (teamAccess.roleOf(actor.userId, teamId) != TeamRole.OWNER) throw NotATeamOwner()
    }

    fun isMember(
        actor: Actor,
        teamId: UUID,
    ): Boolean = actor.isAdmin || teamAccess.roleOf(actor.userId, teamId) != null

    private fun requireTeam(teamId: UUID) {
        if (!teamAccess.teamExists(teamId)) throw TeamNotFound(teamId)
    }
}
