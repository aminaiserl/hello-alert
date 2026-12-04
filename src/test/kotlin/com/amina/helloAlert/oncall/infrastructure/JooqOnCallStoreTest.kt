package com.amina.helloAlert.oncall.infrastructure

import com.amina.helloAlert.oncall.application.OnCallStoreContract
import com.amina.helloAlert.support.IntegrationTest
import com.amina.helloAlert.support.TestFixtures
import org.springframework.beans.factory.annotation.Autowired
import java.util.UUID

@IntegrationTest
class JooqOnCallStoreTest : OnCallStoreContract() {
    @Autowired
    private lateinit var fixtures: TestFixtures

    @Autowired
    private lateinit var jooqStore: JooqOnCallStore

    override val store get() = jooqStore

    override fun givenTeam(): UUID = fixtures.team()

    override fun givenUser(): UUID = fixtures.user().id
}
