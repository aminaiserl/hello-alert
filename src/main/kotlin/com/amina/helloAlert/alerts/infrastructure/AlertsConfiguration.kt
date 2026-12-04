package com.amina.helloAlert.alerts.infrastructure

import com.amina.helloAlert.alerts.application.AlertStore
import com.amina.helloAlert.alerts.application.AlertTransactions
import com.amina.helloAlert.alerts.application.Alerting
import com.amina.helloAlert.alerts.application.EscalationQueue
import com.amina.helloAlert.identity.application.TeamAccess
import com.amina.helloAlert.identity.application.TeamAuthorization
import com.amina.helloAlert.identity.application.UserDirectory
import com.amina.helloAlert.notifications.application.Notifier
import com.amina.helloAlert.oncall.application.OnCallDirectory
import com.amina.helloAlert.servicecatalog.application.ServiceDirectory
import org.slf4j.LoggerFactory
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.scheduling.annotation.EnableScheduling
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Component
import java.time.Clock

/** Enables `@Scheduled` jobs for the whole application (alerts own the first one: escalation). */
@Configuration
@EnableScheduling
class AlertsConfiguration {
    /** Also the module's public `AlertDirectory` bean. */
    @Bean
    fun alerting(
        store: AlertStore,
        queue: EscalationQueue,
        services: ServiceDirectory,
        onCall: OnCallDirectory,
        teamAccess: TeamAccess,
        users: UserDirectory,
        notifier: Notifier,
        authorization: TeamAuthorization,
        transactions: AlertTransactions,
        clock: Clock,
    ): Alerting = Alerting(store, queue, services, onCall, teamAccess, users, notifier, authorization, transactions, clock)
}

/**
 * Runs due escalation steps. Disable with `helloalert.alerts.escalation.poller-enabled=false` (integration
 * tests do, and drive [Alerting.processDueEscalations] with their own clock instead).
 */
@Component
@ConditionalOnProperty(name = ["helloalert.alerts.escalation.poller-enabled"], havingValue = "true", matchIfMissing = true)
class EscalationPoller(
    private val alerting: Alerting,
) {
    private val log = LoggerFactory.getLogger(javaClass)

    @Scheduled(fixedDelayString = "\${helloalert.alerts.escalation.poll-interval:PT15S}")
    fun poll() {
        try {
            val handled = alerting.processDueEscalations()
            if (handled > 0) log.info("Ran {} escalation steps", handled)
        } catch (exception: RuntimeException) {
            log.warn("Escalation polling failed; retrying on the next run", exception)
        }
    }
}
