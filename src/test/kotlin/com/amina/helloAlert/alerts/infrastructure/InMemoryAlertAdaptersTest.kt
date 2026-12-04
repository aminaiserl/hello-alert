package com.amina.helloAlert.alerts.infrastructure

import com.amina.helloAlert.alerts.application.AlertStoreContract
import com.amina.helloAlert.alerts.application.EscalationQueueContract
import java.util.UUID

class InMemoryAlertStoreTest : AlertStoreContract() {
    override val store = InMemoryAlertStore()

    override fun givenTeam(): UUID = UUID.randomUUID()

    override fun givenUser(): UUID = UUID.randomUUID()

    override fun givenService(teamId: UUID): UUID = UUID.randomUUID()
}

class InMemoryEscalationQueueTest : EscalationQueueContract() {
    override val queue = InMemoryEscalationQueue()

    override fun givenAlert(): UUID = UUID.randomUUID()
}
