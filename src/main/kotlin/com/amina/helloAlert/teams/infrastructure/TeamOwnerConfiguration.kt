package com.amina.helloAlert.teams.infrastructure

import com.amina.helloAlert.teams.application.TeamOwnerStore
import com.amina.helloAlert.teams.application.CreateTeamWithOwner
import com.amina.helloAlert.teams.application.PasswordHasher
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder
import org.springframework.security.crypto.password.PasswordEncoder

@Configuration
class TeamOwnerConfiguration {
    @Bean
    fun teamOwnerStore(): TeamOwnerStore = InMemoryTeamOwnerStore()

    @Bean
    fun createTeamWithOwner(store: TeamOwnerStore, passwordHasher: PasswordHasher): CreateTeamWithOwner =
        CreateTeamWithOwner(store, passwordHasher)

    @Bean
    fun passwordEncoder(): PasswordEncoder = BCryptPasswordEncoder()
}
