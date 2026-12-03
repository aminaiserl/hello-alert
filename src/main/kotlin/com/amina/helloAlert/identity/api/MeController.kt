package com.amina.helloAlert.identity.api

import com.amina.helloAlert.identity.application.CurrentActor
import com.amina.helloAlert.identity.application.TeamAccess
import com.amina.helloAlert.identity.application.TeamRole
import io.swagger.v3.oas.annotations.Operation
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController
import java.util.UUID

@RestController
@RequestMapping("/api/v1/me")
class MeController(
    private val currentActor: CurrentActor,
    private val teamAccess: TeamAccess,
) {
    @GetMapping
    @Operation(summary = "The authenticated user and their team memberships")
    fun me(): MeResponse {
        val actor = currentActor.get()
        return MeResponse(
            id = actor.userId,
            email = actor.email,
            fullName = actor.fullName,
            isAdmin = actor.isAdmin,
            teams = teamAccess.teamsOf(actor.userId).map { MeTeamResponse(it.teamId, it.teamName, it.role) },
        )
    }
}

data class MeResponse(
    val id: UUID,
    val email: String,
    val fullName: String,
    val isAdmin: Boolean,
    val teams: List<MeTeamResponse>,
)

data class MeTeamResponse(
    val teamId: UUID,
    val teamName: String,
    val role: TeamRole,
)
