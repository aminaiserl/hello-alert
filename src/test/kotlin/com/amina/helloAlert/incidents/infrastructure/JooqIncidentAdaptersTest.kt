package com.amina.helloAlert.incidents.infrastructure

import com.amina.helloAlert.incidents.application.Incident
import com.amina.helloAlert.incidents.application.IncidentStatus
import com.amina.helloAlert.incidents.application.IncidentStoreContract
import com.amina.helloAlert.incidents.application.TimelineStoreContract
import com.amina.helloAlert.support.IntegrationTest
import com.amina.helloAlert.support.TestFixtures
import org.springframework.beans.factory.annotation.Autowired
import java.time.Instant
import java.util.UUID

@IntegrationTest
class JooqIncidentStoreTest : IncidentStoreContract() {
    @Autowired
    private lateinit var fixtures: TestFixtures

    @Autowired
    private lateinit var jooqStore: JooqIncidentStore

    override val store get() = jooqStore

    override fun givenTeam(): UUID = fixtures.team()

    override fun givenUser(): UUID = fixtures.user().id
}

@IntegrationTest
class JooqTimelineStoreTest : TimelineStoreContract() {
    @Autowired
    private lateinit var fixtures: TestFixtures

    @Autowired
    private lateinit var incidents: JooqIncidentStore

    @Autowired
    private lateinit var jooqStore: JooqTimelineStore

    override val store get() = jooqStore

    override fun givenIncident(): UUID {
        val team = fixtures.team()
        val user = fixtures.user().id
        val now = Instant.now()
        val incident =
            Incident(UUID.randomUUID(), team, incidents.nextNumber(team), "Title", IncidentStatus.OPEN, 2, false, user, user, now, now)
        incidents.insert(incident)
        return incident.id
    }

    override fun givenUser(): UUID = fixtures.user().id
}
