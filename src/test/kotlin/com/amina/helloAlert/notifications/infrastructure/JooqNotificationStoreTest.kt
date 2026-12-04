package com.amina.helloAlert.notifications.infrastructure

import com.amina.helloAlert.notifications.application.NotificationStoreContract
import com.amina.helloAlert.support.IntegrationTest
import com.amina.helloAlert.support.TestFixtures
import org.springframework.beans.factory.annotation.Autowired
import java.util.UUID

@IntegrationTest
class JooqNotificationStoreTest : NotificationStoreContract() {
    @Autowired
    private lateinit var fixtures: TestFixtures

    @Autowired
    private lateinit var jooqStore: JooqNotificationStore

    override val store get() = jooqStore

    override fun givenUser(): UUID = fixtures.user().id
}
