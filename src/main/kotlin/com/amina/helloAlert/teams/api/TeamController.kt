package com.amina.helloAlert.teams.api

import com.amina.helloAlert.identity.application.CurrentActor
import com.amina.helloAlert.identity.application.TeamMember
import com.amina.helloAlert.identity.application.TeamRole
import com.amina.helloAlert.teams.application.CreateTeamWithOwner
import com.amina.helloAlert.teams.application.CreateTeamWithOwnerCommand
import com.amina.helloAlert.teams.application.ExistingOwner
import com.amina.helloAlert.teams.application.InvalidTeamCreation
import com.amina.helloAlert.teams.application.NewOwner
import com.amina.helloAlert.teams.application.OwnerChoice
import com.amina.helloAlert.teams.application.TeamDetail
import com.amina.helloAlert.teams.application.TeamListItem
import com.amina.helloAlert.teams.application.TeamMembership
import com.amina.helloAlert.teams.application.TeamQueries
import com.amina.helloAlert.teams.application.TeamSummary
import com.amina.helloAlert.teams.domain.TeamWithOwner
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.security.SecurityRequirement
import org.springframework.http.HttpStatus
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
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
    private val teamQueries: TeamQueries,
    private val teamMembership: TeamMembership,
) {
    @GetMapping
    @Operation(
        summary = "Teams visible to the caller (all teams for the administrator)",
        security = [SecurityRequirement(name = "basicAuth")],
    )
    fun list(): List<TeamSummaryResponse> = teamQueries.list(currentActor.get()).map(TeamSummaryResponse::from)

    @GetMapping("/{teamId}")
    @Operation(summary = "Team detail with its members", security = [SecurityRequirement(name = "basicAuth")])
    fun get(
        @PathVariable teamId: UUID,
    ): TeamDetailResponse = TeamDetailResponse.from(teamQueries.get(currentActor.get(), teamId))

    @PostMapping("/{teamId}/members")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Add an existing user by email as RESPONDER", security = [SecurityRequirement(name = "basicAuth")])
    fun addMember(
        @PathVariable teamId: UUID,
        @RequestBody request: AddTeamMemberRequest,
    ): TeamMemberResponse = TeamMemberResponse.from(teamMembership.addMember(currentActor.get(), teamId, request.email))

    @DeleteMapping("/{teamId}/members/{userId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Remove a member", security = [SecurityRequirement(name = "basicAuth")])
    fun removeMember(
        @PathVariable teamId: UUID,
        @PathVariable userId: UUID,
    ) = teamMembership.removeMember(currentActor.get(), teamId, userId)

    @PostMapping("/{teamId}/ownership")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Transfer ownership (administrator)", security = [SecurityRequirement(name = "basicAuth")])
    fun transferOwnership(
        @PathVariable teamId: UUID,
        @RequestBody request: TransferOwnershipRequest,
    ) = teamMembership.transferOwnership(currentActor.get(), teamId, request.userId)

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

data class AddTeamMemberRequest(
    val email: String,
)

data class TransferOwnershipRequest(
    val userId: UUID,
)

data class TeamMemberResponse(
    val userId: UUID,
    val email: String,
    val fullName: String,
    val role: TeamRole,
) {
    companion object {
        fun from(member: TeamMember) = TeamMemberResponse(member.userId, member.email, member.fullName, member.role)
    }
}

data class TeamSummaryResponse(
    val id: UUID,
    val name: String,
    val description: String?,
    val createdAt: Instant,
    val owner: TeamMemberResponse?,
    val memberCount: Int,
    val myRole: TeamRole?,
) {
    companion object {
        fun from(item: TeamListItem) = of(item.team, item.myRole)

        fun of(
            team: TeamSummary,
            myRole: TeamRole?,
        ) = TeamSummaryResponse(
            id = team.id,
            name = team.name,
            description = team.description,
            createdAt = team.createdAt,
            owner = team.owner?.let(TeamMemberResponse::from),
            memberCount = team.memberCount,
            myRole = myRole,
        )
    }
}

data class TeamDetailResponse(
    val id: UUID,
    val name: String,
    val description: String?,
    val createdAt: Instant,
    val owner: TeamMemberResponse?,
    val memberCount: Int,
    val myRole: TeamRole?,
    val members: List<TeamMemberResponse>,
) {
    companion object {
        fun from(detail: TeamDetail): TeamDetailResponse {
            val summary = TeamSummaryResponse.of(detail.team, detail.myRole)
            return TeamDetailResponse(
                id = summary.id,
                name = summary.name,
                description = summary.description,
                createdAt = summary.createdAt,
                owner = summary.owner,
                memberCount = summary.memberCount,
                myRole = summary.myRole,
                members = detail.members.map(TeamMemberResponse::from),
            )
        }
    }
}
