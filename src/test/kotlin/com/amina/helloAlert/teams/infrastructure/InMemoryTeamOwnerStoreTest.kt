package com.amina.helloAlert.teams.infrastructure

import com.amina.helloAlert.teams.application.TeamOwnerStoreContract
import java.util.UUID

class InMemoryTeamOwnerStoreTest : TeamOwnerStoreContract() {
    override val store = InMemoryTeamOwnerStore()

    override fun givenUser(
        email: String,
        fullName: String,
    ): UUID = store.addUser(email, fullName)

    override fun givenDeactivatedUser(email: String): UUID = store.addUser(email, "Gone User", deactivated = true)

    override fun activeTeamNamed(name: String): Boolean = store.hasActiveTeamNamed(name)

    override fun activeUserWithEmail(email: String): Boolean = store.hasActiveUserWithEmail(email)

    override fun ownerOf(teamId: UUID): UUID? = store.ownerOf(teamId)
}
