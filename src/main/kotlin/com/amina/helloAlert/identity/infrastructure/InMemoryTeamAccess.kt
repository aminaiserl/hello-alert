package com.amina.helloAlert.identity.infrastructure

import com.amina.helloAlert.identity.application.TeamAccess
import com.amina.helloAlert.identity.application.TeamMember
import com.amina.helloAlert.identity.application.TeamMembershipSummary
import com.amina.helloAlert.identity.application.TeamRole
import java.util.UUID

/** In-memory [TeamAccess] for fast unit tests in any module. */
class InMemoryTeamAccess : TeamAccess {
    private data class User(
        val id: UUID,
        val email: String,
        val fullName: String,
    )

    private data class Membership(
        val teamId: UUID,
        val userId: UUID,
        val role: TeamRole,
    )

    private val teams = linkedMapOf<UUID, String>()
    private val users = linkedMapOf<UUID, User>()
    private val memberships = mutableListOf<Membership>()

    fun addTeam(
        teamId: UUID = UUID.randomUUID(),
        name: String = "Team $teamId",
    ): UUID = synchronized(this) { teamId.also { teams[it] = name } }

    fun addMember(
        teamId: UUID,
        role: TeamRole,
        userId: UUID = UUID.randomUUID(),
        email: String = "$userId@example.com",
        fullName: String = "User $userId",
    ): UUID =
        synchronized(this) {
            users[userId] = User(userId, email, fullName)
            memberships.removeIf { it.teamId == teamId && it.userId == userId }
            memberships += Membership(teamId, userId, role)
            userId
        }

    fun removeMember(
        teamId: UUID,
        userId: UUID,
    ): Unit = synchronized(this) { memberships.removeIf { it.teamId == teamId && it.userId == userId } }

    override fun roleOf(
        userId: UUID,
        teamId: UUID,
    ): TeamRole? = synchronized(this) { memberships.firstOrNull { it.userId == userId && it.teamId == teamId }?.role }

    override fun teamsOf(userId: UUID): List<TeamMembershipSummary> =
        synchronized(this) {
            memberships
                .filter { it.userId == userId && teams.containsKey(it.teamId) }
                .map { TeamMembershipSummary(it.teamId, teams.getValue(it.teamId), it.role) }
                .sortedBy { it.teamName.lowercase() }
        }

    override fun membersOf(teamId: UUID): List<TeamMember> =
        synchronized(this) {
            memberships
                .filter { it.teamId == teamId }
                .map { m -> users.getValue(m.userId).let { TeamMember(it.id, it.email, it.fullName, m.role) } }
                .sortedWith(compareBy({ it.fullName.lowercase() }, { it.userId }))
        }

    override fun ownerOf(teamId: UUID): TeamMember? = membersOf(teamId).firstOrNull { it.role == TeamRole.OWNER }

    override fun teamExists(teamId: UUID): Boolean = synchronized(this) { teams.containsKey(teamId) }
}
