package com.amina.helloAlert.teams.infrastructure

import com.amina.helloAlert.identity.application.PasswordHasher
import com.amina.helloAlert.identity.application.TeamAccess
import com.amina.helloAlert.identity.application.TeamAuthorization
import com.amina.helloAlert.identity.application.UserAccountStore
import com.amina.helloAlert.teams.application.CreateTeamWithOwner
import com.amina.helloAlert.teams.application.TeamMembership
import com.amina.helloAlert.teams.application.TeamOwnerStore
import com.amina.helloAlert.teams.application.TeamQueries
import com.amina.helloAlert.teams.application.TeamStore
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import java.time.Clock

@Configuration
class TeamOwnerConfiguration {
    @Bean
    fun createTeamWithOwner(
        store: TeamOwnerStore,
        passwordHasher: PasswordHasher,
        authorization: TeamAuthorization,
        clock: Clock,
    ): CreateTeamWithOwner = CreateTeamWithOwner(store, passwordHasher, authorization, clock)

    @Bean
    fun teamQueries(
        store: TeamStore,
        teamAccess: TeamAccess,
        authorization: TeamAuthorization,
    ): TeamQueries = TeamQueries(store, teamAccess, authorization)

    @Bean
    fun teamMembership(
        store: TeamStore,
        users: UserAccountStore,
        teamAccess: TeamAccess,
        authorization: TeamAuthorization,
        clock: Clock,
    ): TeamMembership = TeamMembership(store, users, teamAccess, authorization, clock)
}
