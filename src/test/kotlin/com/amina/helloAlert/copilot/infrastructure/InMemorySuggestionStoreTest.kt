package com.amina.helloAlert.copilot.infrastructure

import com.amina.helloAlert.copilot.application.SuggestionStoreContract
import java.util.UUID

class InMemorySuggestionStoreTest : SuggestionStoreContract() {
    override val store = InMemorySuggestionStore()

    override fun givenIncident(teamId: UUID): UUID = UUID.randomUUID()

    override fun givenTeam(): UUID = UUID.randomUUID()

    override fun givenUser(): UUID = UUID.randomUUID()
}
