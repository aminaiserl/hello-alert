package com.amina.helloAlert.teams.api

import com.amina.helloAlert.shared.api.ApiError
import com.amina.helloAlert.teams.application.CreateTeamWithOwner
import com.amina.helloAlert.teams.application.CreateTeamWithOwnerCommand
import com.amina.helloAlert.teams.application.InvalidTeamCreation
import com.amina.helloAlert.teams.application.OwnerAlreadyExists
import com.amina.helloAlert.teams.application.TeamAlreadyExists
import com.amina.helloAlert.teams.application.TeamCreationException
import com.amina.helloAlert.teams.domain.TeamWithOwner
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.security.SecurityRequirement
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.ExceptionHandler
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController
import org.springframework.web.bind.annotation.RestControllerAdvice
import java.time.Instant
import java.util.UUID

@RestController
@RequestMapping("/api/v1/teams")
class TeamController(
    private val createTeamWithOwner: CreateTeamWithOwner,
) {
    @PostMapping
    @Operation(
        summary = "Create a team and its owner account",
        description = "Available to the instance administrator.",
        security = [SecurityRequirement(name = "basicAuth")],
    )
    fun create(
        @RequestBody request: CreateTeamRequest,
    ): ResponseEntity<TeamResponse> {
        val created =
            createTeamWithOwner.execute(
                CreateTeamWithOwnerCommand(
                    name = request.name,
                    description = request.description,
                    ownerEmail = request.owner.email,
                    ownerFullName = request.owner.fullName,
                    ownerPassword = request.owner.defaultPassword,
                ),
            )
        return ResponseEntity.status(HttpStatus.CREATED).body(TeamResponse.from(created))
    }
}

data class CreateTeamRequest(
    val name: String,
    val description: String? = null,
    val owner: CreateOwnerRequest,
)

data class CreateOwnerRequest(
    val email: String,
    val fullName: String,
    val defaultPassword: String,
)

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

@RestControllerAdvice(assignableTypes = [TeamController::class])
class TeamApiExceptionHandler {
    @ExceptionHandler(InvalidTeamCreation::class)
    fun invalid(exception: InvalidTeamCreation) =
        ApiError.response(
            HttpStatus.BAD_REQUEST,
            "INVALID_TEAM_OR_OWNER",
            exception.message ?: "Invalid team or owner details",
        )

    @ExceptionHandler(TeamAlreadyExists::class)
    fun duplicateTeam(exception: TeamAlreadyExists) =
        ApiError.response(
            HttpStatus.CONFLICT,
            "TEAM_ALREADY_EXISTS",
            exception.message ?: "A team with this name already exists",
        )

    @ExceptionHandler(OwnerAlreadyExists::class)
    fun duplicateOwner(exception: OwnerAlreadyExists) =
        ApiError.response(
            HttpStatus.CONFLICT,
            "OWNER_ALREADY_EXISTS",
            exception.message ?: "An account with this email already exists",
        )

    @ExceptionHandler(TeamCreationException::class)
    fun creationError(exception: TeamCreationException) =
        ApiError.response(
            HttpStatus.CONFLICT,
            "TEAM_CREATION_CONFLICT",
            exception.message ?: "Team creation conflict",
        )
}
