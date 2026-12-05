package com.amina.helloAlert.devseed.infrastructure

import com.amina.helloAlert.devseed.application.DemoSeed
import com.amina.helloAlert.identity.application.TeamAuthorization
import com.amina.helloAlert.identity.application.UserManagement
import com.amina.helloAlert.knowledge.application.PlaybookLibrary
import com.amina.helloAlert.oncall.application.OnCallScheduling
import com.amina.helloAlert.servicecatalog.application.ServiceCatalog
import com.amina.helloAlert.teams.application.CreateTeamWithOwner
import com.amina.helloAlert.teams.application.TeamMembership
import com.amina.helloAlert.teams.application.TeamQueries
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.context.annotation.Profile
import java.time.Clock

/** The demo seed exists only with the `dev` Spring profile. */
@Configuration
@Profile("dev")
class DevSeedConfiguration {
    @Bean
    fun demoSeed(
        users: UserManagement,
        createTeam: CreateTeamWithOwner,
        teams: TeamQueries,
        membership: TeamMembership,
        services: ServiceCatalog,
        oncall: OnCallScheduling,
        playbooks: PlaybookLibrary,
        authorization: TeamAuthorization,
        clock: Clock,
    ): DemoSeed = DemoSeed(users, createTeam, teams, membership, services, oncall, playbooks, authorization, clock)
}
