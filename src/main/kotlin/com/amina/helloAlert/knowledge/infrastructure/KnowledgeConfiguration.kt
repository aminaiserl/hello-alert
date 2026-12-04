package com.amina.helloAlert.knowledge.infrastructure

import com.amina.helloAlert.identity.application.TeamAuthorization
import com.amina.helloAlert.integrations.llm.EmbeddingModel
import com.amina.helloAlert.knowledge.application.KnowledgeBase
import com.amina.helloAlert.knowledge.application.KnowledgeIndex
import com.amina.helloAlert.knowledge.application.KnowledgeTransactions
import com.amina.helloAlert.knowledge.application.PlaybookCatalog
import com.amina.helloAlert.knowledge.application.PlaybookLibrary
import com.amina.helloAlert.knowledge.application.PlaybookStore
import com.amina.helloAlert.knowledge.application.StoredPlaybookCatalog
import com.amina.helloAlert.servicecatalog.application.ServiceDirectory
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import java.time.Clock

/** The [KnowledgeBase] bean is both the module's `KnowledgeRetriever` and its `KnowledgeIndexer`. */
@Configuration
class KnowledgeConfiguration {
    @Bean
    fun knowledgeBase(
        index: KnowledgeIndex,
        embeddings: EmbeddingModel,
    ): KnowledgeBase = KnowledgeBase(index, embeddings)

    @Bean
    fun playbookCatalog(store: PlaybookStore): PlaybookCatalog = StoredPlaybookCatalog(store)

    @Bean
    fun playbookLibrary(
        store: PlaybookStore,
        index: KnowledgeIndex,
        knowledgeBase: KnowledgeBase,
        services: ServiceDirectory,
        authorization: TeamAuthorization,
        transactions: KnowledgeTransactions,
        clock: Clock,
    ): PlaybookLibrary = PlaybookLibrary(store, index, knowledgeBase, services, authorization, transactions, clock)
}
