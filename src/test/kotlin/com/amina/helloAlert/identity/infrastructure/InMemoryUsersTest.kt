package com.amina.helloAlert.identity.infrastructure

import com.amina.helloAlert.identity.application.TeamRole
import com.amina.helloAlert.identity.application.UserAccountStoreContract
import com.amina.helloAlert.identity.application.UserDirectoryContract
import org.junit.jupiter.api.Nested
import java.time.Instant
import java.util.UUID

class InMemoryUsersTest {
    private val teamAccess = InMemoryTeamAccess()
    private val users = InMemoryUsers(teamAccess)

    @Nested
    inner class AccountStore : UserAccountStoreContract() {
        override val store = users
        override val teamAccess = this@InMemoryUsersTest.teamAccess

        override fun givenResponderIn(userId: UUID): UUID =
            teamAccess.addTeam().also { teamAccess.addMember(it, TeamRole.RESPONDER, userId = userId) }

        override fun passwordHashOf(userId: UUID): String? = users.passwordHashOf(userId)
    }

    @Nested
    inner class Directory : UserDirectoryContract() {
        override val directory = users

        override fun givenUser(
            email: String,
            fullName: String,
        ): UUID = users.add(email = email, fullName = fullName)

        override fun givenDeactivated(userId: UUID) {
            users.deactivate(userId, Instant.now())
        }
    }
}
