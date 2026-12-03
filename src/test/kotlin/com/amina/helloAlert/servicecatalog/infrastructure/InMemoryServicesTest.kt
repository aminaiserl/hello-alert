package com.amina.helloAlert.servicecatalog.infrastructure

import com.amina.helloAlert.servicecatalog.application.ServiceStoreContract
import java.util.UUID

class InMemoryServicesTest : ServiceStoreContract() {
    private val teamNames = mutableMapOf<UUID, String>()

    override val store = InMemoryServices { teamNames[it] }

    override fun givenTeam(name: String): UUID = UUID.randomUUID().also { teamNames[it] = name }
}
