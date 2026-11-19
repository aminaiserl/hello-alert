package com.amina.helloAlert.teams.domain

import java.time.Instant
import java.util.UUID

data class Team(
    val id: UUID,
    val name: String,
    val description: String?,
    val ownerId: UUID,
    val createdAt: Instant,
    val deletedAt: Instant? = null,
)

data class OwnerAccount(
    val id: UUID,
    val email: String,
    val fullName: String,
    val role: String = "OWNER",
    val createdAt: Instant,
    val deletedAt: Instant? = null,
)

data class TeamWithOwner(
    val team: Team,
    val owner: OwnerAccount,
)
