package com.amina.helloAlert.notifications.infrastructure

import com.amina.helloAlert.notifications.application.NotificationStoreContract
import java.util.UUID

class InMemoryNotificationStoreTest : NotificationStoreContract() {
    override val store = InMemoryNotificationStore()

    override fun givenUser(): UUID = UUID.randomUUID()
}
