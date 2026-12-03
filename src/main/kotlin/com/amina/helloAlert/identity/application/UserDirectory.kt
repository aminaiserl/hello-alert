package com.amina.helloAlert.identity.application

import java.util.UUID

/** Public identity API: look up active users by id. Used by every module that shows people. */
interface UserDirectory {
    /** The active user with [userId], or null if unknown or deactivated. */
    fun find(userId: UUID): UserSummary?

    /** The active users among [userIds], ordered by full name; unknown or deactivated ids are skipped. */
    fun findAll(userIds: Collection<UUID>): List<UserSummary>
}

data class UserSummary(
    val id: UUID,
    val email: String,
    val fullName: String,
)
