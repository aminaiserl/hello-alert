package com.amina.helloAlert.teams.infrastructure

import com.amina.helloAlert.identity.application.TeamRole
import com.amina.helloAlert.identity.application.UserDirectory
import com.amina.helloAlert.identity.infrastructure.InMemoryTeamAccess
import com.amina.helloAlert.teams.application.AlreadyAMember
import com.amina.helloAlert.teams.application.TeamStore
import com.amina.helloAlert.teams.application.TeamSummary
import java.time.Instant
import java.util.Locale
import java.util.UUID

/** In-memory [TeamStore] whose memberships live in the given [InMemoryTeamAccess]. */
class InMemoryTeamStore(
    private val access: InMemoryTeamAccess,
    private val users: UserDirectory,
) : TeamStore {
    private data class TeamInfo(
        val name: String,
        val description: String?,
        val createdAt: Instant,
    )

    private val teams = linkedMapOf<UUID, TeamInfo>()

    fun addTeam(
        name: String,
        description: String? = null,
    ): UUID =
        synchronized(this) {
            access.addTeam(name = name).also { teams[it] = TeamInfo(name, description, Instant.EPOCH) }
        }

    override fun listAll(): List<TeamSummary> =
        synchronized(this) { teams.keys.mapNotNull(::find).sortedBy { it.name.lowercase(Locale.ROOT) } }

    override fun listForMember(userId: UUID): List<TeamSummary> =
        synchronized(this) {
            val memberOf = access.teamsOf(userId).map { it.teamId }.toSet()
            listAll().filter { it.id in memberOf }
        }

    override fun find(teamId: UUID): TeamSummary? =
        synchronized(this) {
            val info = teams[teamId] ?: return null
            TeamSummary(teamId, info.name, info.description, info.createdAt, access.ownerOf(teamId), access.membersOf(teamId).size)
        }

    override fun addResponder(
        teamId: UUID,
        userId: UUID,
        at: Instant,
    ): Unit =
        synchronized(this) {
            if (access.roleOf(userId, teamId) != null) throw AlreadyAMember()
            put(teamId, userId, TeamRole.RESPONDER)
        }

    override fun removeMember(
        teamId: UUID,
        userId: UUID,
        at: Instant,
    ): Boolean =
        synchronized(this) {
            if (access.roleOf(userId, teamId) == null) return false
            access.removeMember(teamId, userId)
            true
        }

    override fun transferOwnership(
        teamId: UUID,
        newOwnerId: UUID,
        at: Instant,
    ): Unit =
        synchronized(this) {
            access.ownerOf(teamId)?.let { put(teamId, it.userId, TeamRole.RESPONDER) }
            put(teamId, newOwnerId, TeamRole.OWNER)
        }

    private fun put(
        teamId: UUID,
        userId: UUID,
        role: TeamRole,
    ) {
        val user = requireNotNull(users.find(userId)) { "Unknown user $userId" }
        access.addMember(teamId, role, userId = userId, email = user.email, fullName = user.fullName)
    }
}
