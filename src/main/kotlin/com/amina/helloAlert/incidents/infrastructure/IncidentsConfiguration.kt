package com.amina.helloAlert.incidents.infrastructure

import com.amina.helloAlert.alerts.application.AlertDirectory
import com.amina.helloAlert.identity.application.TeamAccess
import com.amina.helloAlert.identity.application.TeamAuthorization
import com.amina.helloAlert.identity.application.UserDirectory
import com.amina.helloAlert.incidents.application.IncidentEventPublisher
import com.amina.helloAlert.incidents.application.IncidentManagement
import com.amina.helloAlert.incidents.application.IncidentStore
import com.amina.helloAlert.incidents.application.IncidentTimelineService
import com.amina.helloAlert.incidents.application.IncidentTransactions
import com.amina.helloAlert.incidents.application.TimelineStore
import org.springframework.context.ApplicationEventPublisher
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import java.time.Clock

@Configuration
class IncidentsConfiguration {
    /**
     * Publishes inside the caller's transaction (every publishing use case runs in one), so
     * `@TransactionalEventListener(phase = AFTER_COMMIT)` listeners see the events once it commits.
     */
    @Bean
    fun incidentEventPublisher(publisher: ApplicationEventPublisher): IncidentEventPublisher =
        IncidentEventPublisher { publisher.publishEvent(it) }

    /** The module's public `IncidentTimeline` bean. */
    @Bean
    fun incidentTimeline(
        incidents: IncidentStore,
        store: TimelineStore,
        events: IncidentEventPublisher,
        transactions: IncidentTransactions,
    ): IncidentTimelineService = IncidentTimelineService({ incidents.get(it)?.teamId }, store, events, transactions)

    /** Also the module's public `IncidentReader` bean. */
    @Bean
    fun incidentManagement(
        store: IncidentStore,
        timeline: IncidentTimelineService,
        alerts: AlertDirectory,
        teamAccess: TeamAccess,
        users: UserDirectory,
        authorization: TeamAuthorization,
        transactions: IncidentTransactions,
        events: IncidentEventPublisher,
        clock: Clock,
    ): IncidentManagement = IncidentManagement(store, timeline, alerts, teamAccess, users, authorization, transactions, events, clock)
}
