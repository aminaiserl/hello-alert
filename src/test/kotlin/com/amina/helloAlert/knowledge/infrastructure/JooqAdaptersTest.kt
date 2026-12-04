package com.amina.helloAlert.knowledge.infrastructure

import com.amina.helloAlert.knowledge.application.KnowledgeIndexContract
import com.amina.helloAlert.knowledge.application.PlaybookStoreContract
import com.amina.helloAlert.support.IntegrationTest
import org.jooq.DSLContext
import org.springframework.beans.factory.annotation.Autowired
import java.sql.Timestamp
import java.time.Instant
import java.util.UUID

@IntegrationTest
class JooqPlaybooksTest : PlaybookStoreContract() {
    @Autowired
    private lateinit var dsl: DSLContext

    @Autowired
    private lateinit var jooqPlaybooks: JooqPlaybooks

    override val store get() = jooqPlaybooks

    override fun givenTeam(): UUID = givenTeam(dsl)

    override fun givenService(teamId: UUID): UUID =
        UUID.randomUUID().also {
            dsl.execute(
                "INSERT INTO services (id, name, team_id, created_at, updated_at) VALUES (?, ?, ?, ?, ?)",
                it,
                "Service $it",
                teamId,
                Timestamp.from(Instant.now()),
                Timestamp.from(Instant.now()),
            )
        }
}

@IntegrationTest
class JooqKnowledgeIndexTest : KnowledgeIndexContract() {
    @Autowired
    private lateinit var dsl: DSLContext

    @Autowired
    private lateinit var jooqKnowledgeIndex: JooqKnowledgeIndex

    override val index get() = jooqKnowledgeIndex

    override fun givenTeam(): UUID = givenTeam(dsl)
}

private fun givenTeam(dsl: DSLContext): UUID =
    UUID.randomUUID().also {
        dsl.execute("INSERT INTO teams (id, name, created_at) VALUES (?, ?, ?)", it, "Team $it", Timestamp.from(Instant.now()))
    }
