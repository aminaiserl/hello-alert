package com.amina.helloAlert.knowledge.infrastructure

import com.amina.helloAlert.knowledge.application.KnowledgeIndexContract
import com.amina.helloAlert.knowledge.application.PlaybookStoreContract
import java.util.UUID

class InMemoryPlaybooksTest : PlaybookStoreContract() {
    override val store = InMemoryPlaybooks()

    override fun givenTeam(): UUID = UUID.randomUUID()

    override fun givenService(teamId: UUID): UUID = UUID.randomUUID()
}

class InMemoryKnowledgeIndexTest : KnowledgeIndexContract() {
    override val index = InMemoryKnowledgeIndex()

    override fun givenTeam(): UUID = UUID.randomUUID()
}
