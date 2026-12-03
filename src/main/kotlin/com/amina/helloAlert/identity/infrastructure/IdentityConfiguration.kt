package com.amina.helloAlert.identity.infrastructure

import com.amina.helloAlert.identity.application.PasswordHasher
import com.amina.helloAlert.identity.application.TeamAccess
import com.amina.helloAlert.identity.application.TeamAuthorization
import com.amina.helloAlert.identity.application.UserAccountStore
import com.amina.helloAlert.identity.application.UserManagement
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import java.time.Clock

@Configuration
class IdentityConfiguration {
    @Bean
    fun userManagement(
        store: UserAccountStore,
        passwordHasher: PasswordHasher,
        authorization: TeamAuthorization,
        teamAccess: TeamAccess,
        clock: Clock,
    ): UserManagement = UserManagement(store, passwordHasher, authorization, teamAccess, clock)
}
