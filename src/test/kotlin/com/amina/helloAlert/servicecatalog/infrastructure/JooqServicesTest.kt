package com.amina.helloAlert.servicecatalog.infrastructure

import com.amina.helloAlert.servicecatalog.application.ServiceStoreContract
import com.amina.helloAlert.support.IntegrationTest
import org.jooq.DSLContext
import org.springframework.beans.factory.annotation.Autowired
import java.sql.Timestamp
import java.time.Instant
import java.util.UUID

@IntegrationTest
class JooqServicesTest : ServiceStoreContract() {
    @Autowired
    private lateinit var dsl: DSLContext

    @Autowired
    private lateinit var jooqServices: JooqServices

    override val store get() = jooqServices

    override fun givenTeam(name: String): UUID =
        UUID.randomUUID().also {
            dsl.execute("INSERT INTO teams (id, name, created_at) VALUES (?, ?, ?)", it, name, Timestamp.from(Instant.now()))
        }
}
