package com.amina.helloAlert.servicecatalog.infrastructure

import com.amina.helloAlert.identity.application.TeamAccess
import com.amina.helloAlert.identity.application.TeamAuthorization
import com.amina.helloAlert.servicecatalog.application.ServiceCatalog
import com.amina.helloAlert.servicecatalog.application.ServiceStore
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import java.time.Clock

@Configuration
class ServiceCatalogConfiguration {
    @Bean
    fun serviceCatalog(
        store: ServiceStore,
        authorization: TeamAuthorization,
        teamAccess: TeamAccess,
        clock: Clock,
    ): ServiceCatalog = ServiceCatalog(store, authorization, teamAccess, clock)
}
