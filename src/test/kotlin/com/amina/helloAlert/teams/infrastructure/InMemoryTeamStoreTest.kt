package com.amina.helloAlert.teams.infrastructure

import com.amina.helloAlert.identity.application.TeamRole
import com.amina.helloAlert.identity.infrastructure.InMemoryTeamAccess
import com.amina.helloAlert.identity.infrastructure.InMemoryUsers
import com.amina.helloAlert.teams.application.TeamStoreContract
import java.util.UUID

class InMemoryTeamStoreTest : TeamStoreContract() {
    override val access = InMemoryTeamAccess()
    private val users = InMemoryUsers(access)
    override val store = InMemoryTeamStore(access, users)

    override fun givenTeam(
        name: String,
        description: String?,
    ): UUID = store.addTeam(name, description)

    override fun givenUser(fullName: String): UUID = users.add(email = "${UUID.randomUUID()}@example.com", fullName = fullName)

    override fun givenMember(
        teamId: UUID,
        userId: UUID,
        role: TeamRole,
    ) {
        val user = users.find(userId)!!
        access.addMember(teamId, role, userId = userId, email = user.email, fullName = user.fullName)
    }
}
