package com.amina.helloAlert.copilot.infrastructure

import com.amina.helloAlert.copilot.application.SuggestionStoreContract
import com.amina.helloAlert.incidents.application.Incident
import com.amina.helloAlert.incidents.application.IncidentStatus
import com.amina.helloAlert.incidents.infrastructure.JooqIncidentStore
import com.amina.helloAlert.support.IntegrationTest
import com.amina.helloAlert.support.TestFixtures
import org.springframework.beans.factory.annotation.Autowired
import java.time.Instant
import java.util.UUID

@IntegrationTest
class JooqSuggestionStoreTest : SuggestionStoreContract() {
    @Autowired
    private lateinit var fixtures: TestFixtures

    @Autowired
    private lateinit var incidents: JooqIncidentStore

    @Autowired
    private lateinit var jooqStore: JooqSuggestionStore

    override val store get() = jooqStore

    override fun givenIncident(teamId: UUID): UUID {
        val user = fixtures.user().id
        val now = Instant.now()
        val incident =
            Incident(UUID.randomUUID(), teamId, incidents.nextNumber(teamId), "Title", IncidentStatus.OPEN, 2, false, user, user, now, now)
        incidents.insert(incident)
        return incident.id
    }

    override fun givenTeam(): UUID = fixtures.team()

    override fun givenUser(): UUID = fixtures.user().id
}
