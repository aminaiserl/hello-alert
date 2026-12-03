package com.amina.helloAlert.teams.api

import com.amina.helloAlert.identity.application.CurrentActor
import com.amina.helloAlert.teams.application.CreateTeamWithOwner
import com.amina.helloAlert.teams.application.CreateTeamWithOwnerCommand
import com.amina.helloAlert.teams.application.ExistingOwner
import com.amina.helloAlert.teams.application.InvalidTeamCreation
import com.amina.helloAlert.teams.application.NewOwner
import com.amina.helloAlert.teams.application.OwnerChoice
import com.amina.helloAlert.teams.domain.TeamWithOwner
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.security.SecurityRequirement
import org.springframework.http.HttpStatus
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController
import java.time.Instant
import java.util.UUID

@RestController
@RequestMapping("/api/v1/teams")
class TeamController(
    private val currentActor: CurrentActor,
    private val createTeamWithOwner: CreateTeamWithOwner,
) {
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(
        summary = "Create a team with a new or an existing owner",
        description = "Available to the instance administrator.",
        security = [SecurityRequirement(name = "basicAuth")],
    )
    fun create(
        @RequestBody request: CreateTeamRequest,
    ): TeamResponse {
        val created =
            createTeamWithOwner.execute(
                currentActor.get(),
                CreateTeamWithOwnerCommand(request.name, request.description, request.ownerChoice()),
            )
        return TeamResponse.from(created)
    }
}

data class CreateTeamRequest(
    val name: String,
    val description: String? = null,
    val owner: CreateOwnerRequest? = null,
    val ownerUserId: UUID? = null,
) {
    fun ownerChoice(): OwnerChoice =
        when {
            owner != null && ownerUserId == null -> NewOwner(owner.email, owner.fullName, owner.defaultPassword)
            owner == null && ownerUserId != null -> ExistingOwner(ownerUserId)
            else -> throw InvalidTeamCreation("Provide either a new owner or ownerUserId")
        }
}

data class CreateOwnerRequest(
    val email: String,
    val fullName: String,
    val defaultPassword: String,
) {
    override fun toString() = "CreateOwnerRequest(email=$email, fullName=$fullName)"
}

data class TeamResponse(
    val id: UUID,
    val name: String,
    val description: String?,
    val owner: OwnerResponse,
    val createdAt: Instant,
) {
    companion object {
        fun from(value: TeamWithOwner) =
            TeamResponse(
                id = value.team.id,
                name = value.team.name,
                description = value.team.description,
                owner =
                    OwnerResponse(
                        id = value.owner.id,
                        email = value.owner.email,
                        fullName = value.owner.fullName,
                        role = value.owner.role,
                    ),
                createdAt = value.team.createdAt,
            )
    }
}

data class OwnerResponse(
    val id: UUID,
    val email: String,
    val fullName: String,
    val role: String,
)
