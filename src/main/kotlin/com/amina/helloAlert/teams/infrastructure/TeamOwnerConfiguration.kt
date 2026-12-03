package com.amina.helloAlert.teams.infrastructure

import com.amina.helloAlert.teams.application.CreateTeamWithOwner
import com.amina.helloAlert.teams.application.PasswordHasher
import com.amina.helloAlert.teams.application.TeamOwnerStore
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import java.time.Clock

@Configuration
class TeamOwnerConfiguration {
    @Bean
    fun createTeamWithOwner(
        store: TeamOwnerStore,
        passwordHasher: PasswordHasher,
        clock: Clock,
    ): CreateTeamWithOwner = CreateTeamWithOwner(store, passwordHasher, clock)
}
