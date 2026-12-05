package com.amina.helloAlert.copilot.infrastructure

import com.amina.helloAlert.copilot.application.Copilot
import com.amina.helloAlert.copilot.application.CopilotTransactions
import com.amina.helloAlert.copilot.application.SuggestionStore
import com.amina.helloAlert.identity.application.TeamAuthorization
import com.amina.helloAlert.incidents.application.IncidentReader
import com.amina.helloAlert.incidents.application.IncidentTimeline
import com.amina.helloAlert.integrations.llm.ChatModel
import com.amina.helloAlert.knowledge.application.KnowledgeRetriever
import com.amina.helloAlert.knowledge.application.PlaybookCatalog
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import java.time.Clock

@Configuration
class CopilotConfiguration {
    @Bean
    fun copilot(
        incidents: IncidentReader,
        timeline: IncidentTimeline,
        retriever: KnowledgeRetriever,
        catalog: PlaybookCatalog,
        chat: ChatModel,
        store: SuggestionStore,
        authorization: TeamAuthorization,
        transactions: CopilotTransactions,
        clock: Clock,
    ): Copilot = Copilot(incidents, timeline, retriever, catalog, chat, store, authorization, transactions, clock)
}
