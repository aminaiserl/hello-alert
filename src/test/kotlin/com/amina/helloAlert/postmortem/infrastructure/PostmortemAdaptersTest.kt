package com.amina.helloAlert.postmortem.infrastructure

import com.amina.helloAlert.incidents.application.Incident
import com.amina.helloAlert.incidents.application.IncidentStatus
import com.amina.helloAlert.incidents.infrastructure.JooqIncidentStore
import com.amina.helloAlert.postmortem.application.PostmortemStoreContract
import com.amina.helloAlert.postmortem.application.RegenerationQueueContract
import com.amina.helloAlert.support.IntegrationTest
import com.amina.helloAlert.support.TestFixtures
import org.springframework.beans.factory.annotation.Autowired
import java.time.Instant
import java.util.UUID

class InMemoryPostmortemStoreTest : PostmortemStoreContract() {
    override val store = InMemoryPostmortemStore()

    override fun givenTeam(): UUID = UUID.randomUUID()

    override fun givenIncident(teamId: UUID): UUID = UUID.randomUUID()

    override fun givenUser(): UUID = UUID.randomUUID()
}

class InMemoryRegenerationQueueTest : RegenerationQueueContract() {
    override val queue = InMemoryRegenerationQueue()

    override fun givenIncident(): UUID = UUID.randomUUID()
}

/** Seeds teams, users and incidents in PostgreSQL for the jOOQ adapter contracts. */
private fun TestFixtures.incident(
    incidents: JooqIncidentStore,
    teamId: UUID = team(),
): UUID {
    val user = user().id
    val now = Instant.now()
    val incident =
        Incident(UUID.randomUUID(), teamId, incidents.nextNumber(teamId), "Title", IncidentStatus.OPEN, 2, false, user, user, now, now)
    incidents.insert(incident)
    return incident.id
}

@IntegrationTest
class JooqPostmortemStoreTest : PostmortemStoreContract() {
    @Autowired
    private lateinit var fixtures: TestFixtures

    @Autowired
    private lateinit var incidents: JooqIncidentStore

    @Autowired
    private lateinit var jooqStore: JooqPostmortemStore

    override val store get() = jooqStore

    override fun givenTeam(): UUID = fixtures.team()

    override fun givenIncident(teamId: UUID): UUID = fixtures.incident(incidents, teamId)

    override fun givenUser(): UUID = fixtures.user().id
}

@IntegrationTest
class JooqRegenerationQueueTest : RegenerationQueueContract() {
    @Autowired
    private lateinit var fixtures: TestFixtures

    @Autowired
    private lateinit var incidents: JooqIncidentStore

    @Autowired
    private lateinit var jooqQueue: JooqRegenerationQueue

    override val queue get() = jooqQueue

    override fun givenIncident(): UUID = fixtures.incident(incidents)
}
