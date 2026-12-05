package com.amina.helloAlert.devseed.api

import com.amina.helloAlert.devseed.application.DemoSeed
import com.amina.helloAlert.devseed.application.SeededDemo
import com.amina.helloAlert.identity.application.CurrentActor
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.security.SecurityRequirement
import io.swagger.v3.oas.annotations.tags.Tag
import org.springframework.context.annotation.Profile
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController
import java.time.Instant
import java.util.UUID

/** Development only: exists with the `dev` Spring profile; everywhere else the path is 404. */
@RestController
@Profile("dev")
@RequestMapping("/api/v1/dev")
@Tag(name = "dev")
class DevSeedController(
    private val currentActor: CurrentActor,
    private val demoSeed: DemoSeed,
) {
    @PostMapping("/seed")
    @Operation(
        summary = "Create or return the demo data (administrator, dev profile only)",
        security = [SecurityRequirement(name = "basicAuth")],
    )
    fun seed(): DevSeedResponse = DevSeedResponse.from(demoSeed.seed(currentActor.get()))
}

data class DevSeedResponse(
    val team: SeedTeamResponse,
    val password: String,
    val users: List<SeedUserResponse>,
    val services: List<SeedServiceResponse>,
    val playbooks: List<SeedPlaybookResponse>,
    val onCall: SeedOnCallResponse,
) {
    override fun toString() = "DevSeedResponse(team=$team)"

    companion object {
        fun from(seed: SeededDemo) =
            DevSeedResponse(
                team = SeedTeamResponse(seed.team.id, seed.team.name),
                password = seed.password,
                users = seed.users.map { SeedUserResponse(it.account.id, it.account.email, it.account.fullName, it.role.name) },
                services = seed.services.map { SeedServiceResponse(it.id, it.name) },
                playbooks = seed.playbooks.map { SeedPlaybookResponse(it.id, it.title, it.serviceIds.toList()) },
                onCall =
                    SeedOnCallResponse(
                        seed.onCallUser.id,
                        seed.onCallUser.email,
                        seed.onCallUser.fullName,
                        seed.onCall.endsAt,
                        seed.onCall.source.name,
                    ),
            )
    }
}

data class SeedTeamResponse(
    val id: UUID,
    val name: String,
)

data class SeedUserResponse(
    val id: UUID,
    val email: String,
    val fullName: String,
    val role: String,
)

data class SeedServiceResponse(
    val id: UUID,
    val name: String,
)

data class SeedPlaybookResponse(
    val id: UUID,
    val title: String,
    val serviceIds: List<UUID>,
)

data class SeedOnCallResponse(
    val userId: UUID,
    val email: String,
    val fullName: String,
    val endsAt: Instant,
    val source: String,
)
