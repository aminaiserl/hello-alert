package com.amina.helloAlert.postmortem.infrastructure

import com.amina.helloAlert.identity.application.TeamAccess
import com.amina.helloAlert.identity.application.TeamAuthorization
import com.amina.helloAlert.identity.application.UserDirectory
import com.amina.helloAlert.incidents.application.IncidentReader
import com.amina.helloAlert.incidents.application.IncidentTimeline
import com.amina.helloAlert.incidents.application.events.IncidentStatusChanged
import com.amina.helloAlert.incidents.application.events.IncidentTimelineChanged
import com.amina.helloAlert.integrations.llm.ChatModel
import com.amina.helloAlert.knowledge.application.KnowledgeIndexer
import com.amina.helloAlert.postmortem.application.PostmortemDrafting
import com.amina.helloAlert.postmortem.application.PostmortemStore
import com.amina.helloAlert.postmortem.application.PostmortemTransactions
import com.amina.helloAlert.postmortem.application.Postmortems
import com.amina.helloAlert.postmortem.application.RegenerationQueue
import com.amina.helloAlert.postmortem.application.RegenerationSettings
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Value
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Component
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.TransactionDefinition
import org.springframework.transaction.event.TransactionPhase
import org.springframework.transaction.event.TransactionalEventListener
import org.springframework.transaction.support.TransactionTemplate
import java.time.Clock
import java.time.Duration
import java.util.UUID

/**
 * Settings (all optional): `helloalert.postmortem.regeneration.debounce` (default PT10S),
 * `.lease` (PT5M), `.batch-size` (5), `.worker-enabled` (true) and `.poll-interval` (PT5S).
 */
@Configuration
class PostmortemConfiguration {
    @Bean
    fun postmortemDrafting(
        store: PostmortemStore,
        queue: RegenerationQueue,
        incidents: IncidentReader,
        timeline: IncidentTimeline,
        users: UserDirectory,
        chat: ChatModel,
        transactions: PostmortemTransactions,
        clock: Clock,
        @Value("\${helloalert.postmortem.regeneration.debounce:PT10S}") debounce: Duration,
        @Value("\${helloalert.postmortem.regeneration.lease:PT5M}") lease: Duration,
        @Value("\${helloalert.postmortem.regeneration.batch-size:5}") batchSize: Int,
    ): PostmortemDrafting =
        PostmortemDrafting(
            store,
            queue,
            incidents,
            timeline,
            users,
            chat,
            transactions,
            clock,
            RegenerationSettings(debounce, lease, batchSize),
        )

    @Bean
    fun postmortems(
        drafting: PostmortemDrafting,
        store: PostmortemStore,
        incidents: IncidentReader,
        timeline: IncidentTimeline,
        teamAccess: TeamAccess,
        users: UserDirectory,
        authorization: TeamAuthorization,
        indexer: KnowledgeIndexer,
        transactions: PostmortemTransactions,
        clock: Clock,
    ): Postmortems = Postmortems(drafting, store, incidents, timeline, teamAccess, users, authorization, indexer, transactions, clock)
}

/**
 * Marks incidents dirty when they change. Runs after the incident transaction commits, in a new transaction of
 * its own (writes made in an `AFTER_COMMIT` callback would otherwise join the finished transaction). Failures are
 * logged and swallowed: the incident change has already been committed.
 */
@Component
class PostmortemIncidentListener(
    private val drafting: PostmortemDrafting,
    transactionManager: PlatformTransactionManager,
) {
    private val log = LoggerFactory.getLogger(javaClass)
    private val newTransaction =
        TransactionTemplate(transactionManager).apply { propagationBehavior = TransactionDefinition.PROPAGATION_REQUIRES_NEW }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    fun timelineChanged(event: IncidentTimelineChanged) = request(event.incidentId)

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    fun statusChanged(event: IncidentStatusChanged) = request(event.incidentId)

    private fun request(incidentId: UUID) {
        try {
            newTransaction.executeWithoutResult { drafting.requestRegeneration(incidentId) }
        } catch (exception: RuntimeException) {
            log.warn("Could not schedule postmortem regeneration for incident {}", incidentId, exception)
        }
    }
}

/**
 * Regenerates dirty postmortems. Disable with `helloalert.postmortem.regeneration.worker-enabled=false`
 * (integration tests do, and call [PostmortemDrafting.regenerate] or [PostmortemDrafting.processDue] themselves).
 */
@Component
@ConditionalOnProperty(name = ["helloalert.postmortem.regeneration.worker-enabled"], havingValue = "true", matchIfMissing = true)
class PostmortemRegenerationWorker(
    private val drafting: PostmortemDrafting,
) {
    private val log = LoggerFactory.getLogger(javaClass)

    @Scheduled(fixedDelayString = "\${helloalert.postmortem.regeneration.poll-interval:PT5S}")
    fun poll() {
        try {
            val ran = drafting.processDue()
            if (ran > 0) log.info("Regenerated {} postmortem drafts", ran)
        } catch (exception: RuntimeException) {
            log.warn("Postmortem regeneration polling failed; retrying on the next run", exception)
        }
    }
}
