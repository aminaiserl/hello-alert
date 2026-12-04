package com.amina.helloAlert.oncall.infrastructure

import com.amina.helloAlert.identity.application.TeamAccess
import com.amina.helloAlert.identity.application.TeamAuthorization
import com.amina.helloAlert.identity.application.UserDirectory
import com.amina.helloAlert.oncall.application.OnCallScheduling
import com.amina.helloAlert.oncall.application.OnCallStore
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import java.time.Clock

@Configuration
class OnCallConfiguration {
    /** Also the module's public `OnCallDirectory` bean. */
    @Bean
    fun onCallScheduling(
        store: OnCallStore,
        authorization: TeamAuthorization,
        teamAccess: TeamAccess,
        users: UserDirectory,
        clock: Clock,
    ): OnCallScheduling = OnCallScheduling(store, authorization, teamAccess, users, clock)
}
