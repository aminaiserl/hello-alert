package com.amina.helloAlert.identity.infrastructure

import com.amina.helloAlert.identity.application.TeamAccessContract
import com.amina.helloAlert.identity.application.TeamRole
import java.util.UUID

class InMemoryTeamAccessTest : TeamAccessContract() {
    override val access = InMemoryTeamAccess()
    private val names = mutableMapOf<UUID, String>()

    override fun givenTeam(name: String): UUID = access.addTeam(name = name)

    override fun givenMember(
        teamId: UUID,
        fullName: String,
        role: TeamRole,
    ): UUID = access.addMember(teamId, role, fullName = fullName).also { names[it] = fullName }

    override fun givenMemberRemoved(
        teamId: UUID,
        userId: UUID,
    ) = access.removeMember(teamId, userId)

    override fun addExisting(
        teamId: UUID,
        userId: UUID,
        role: TeamRole,
    ) {
        access.addMember(teamId, role, userId = userId, fullName = names.getValue(userId))
    }
}
