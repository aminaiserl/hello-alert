package com.amina.helloAlert.oncall.infrastructure

import com.amina.helloAlert.oncall.application.OnCallStoreContract
import java.util.UUID

class InMemoryOnCallStoreTest : OnCallStoreContract() {
    override val store = InMemoryOnCallStore()

    override fun givenTeam(): UUID = UUID.randomUUID()

    override fun givenUser(): UUID = UUID.randomUUID()
}
