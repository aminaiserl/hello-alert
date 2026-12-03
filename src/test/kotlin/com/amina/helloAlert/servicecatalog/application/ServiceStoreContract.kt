package com.amina.helloAlert.servicecatalog.application

import com.amina.helloAlert.servicecatalog.domain.Service
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.UUID

/** Shared behavioural contract for every [ServiceStore] (and therefore [ServiceDirectory]) implementation. */
abstract class ServiceStoreContract {
    protected abstract val store: ServiceStore

    protected abstract fun givenTeam(name: String): UUID

    private val token = UUID.randomUUID().toString().take(8)
    private val createdAt = Instant.parse("2026-12-01T09:00:00Z")

    @Test
    fun `stores a service and reads it back with its team name`() {
        val team = givenTeam("Team $token")
        val service = service("Checkout $token", team, runbookUrl = "https://runbooks.example/checkout")

        store.insert(service)

        assertEquals(ServiceView(service, "Team $token"), store.get(service.id))
        assertEquals(ServiceInfo(service.id, service.name, team, "Team $token"), store.find(service.id))
        assertNull(store.get(UUID.randomUUID()))
        assertNull(store.find(UUID.randomUUID()))
    }

    @Test
    fun `keeps optional fields empty`() {
        val service = service("Bare $token", givenTeam("Bare team $token"), description = "", runbookUrl = null)

        store.insert(service)

        assertEquals(service, store.get(service.id)?.service)
    }

    @Test
    fun `rejects a second active service with the same name in any case`() {
        store.insert(service("Gateway $token", givenTeam("One $token")))

        assertThrows<ServiceNameTaken> { store.insert(service("GATEWAY $token", givenTeam("Two $token"))) }
    }

    @Test
    fun `updates details and the owning team`() {
        val original = service("Ledger $token", givenTeam("Old $token"))
        store.insert(original)
        val newTeam = givenTeam("New $token")
        val changed =
            original.copy(
                name = "Ledger v2 $token",
                description = "Changed",
                teamId = newTeam,
                runbookUrl = null,
                updatedAt = createdAt.plus(1, ChronoUnit.HOURS),
            )

        assertTrue(store.update(changed))

        assertEquals(ServiceView(changed, "New $token"), store.get(original.id))
        assertFalse(store.update(service("Ghost $token", newTeam)))
    }

    @Test
    fun `rejects renaming onto another active service's name`() {
        val team = givenTeam("Rename $token")
        val first = service("First $token", team)
        store.insert(first)
        store.insert(service("Second $token", team))

        assertThrows<ServiceNameTaken> { store.update(first.copy(name = "second $token")) }
        assertTrue(store.update(first.copy(name = "FIRST $token")))
    }

    @Test
    fun `archived services are hidden and free their name`() {
        val team = givenTeam("Archive $token")
        val service = service("Old $token", team)
        store.insert(service)

        assertTrue(store.archive(service.id, createdAt.plusSeconds(10)))

        assertNull(store.get(service.id))
        assertNull(store.find(service.id))
        assertEquals(emptyList<ServiceInfo>(), store.listForTeam(team))
        assertEquals(emptyList<ServiceView>(), store.search(null, token))
        assertFalse(store.archive(service.id, createdAt.plusSeconds(20)))
        assertFalse(store.update(service.copy(name = "Revived $token")))
        store.insert(service("old $token", team))
    }

    @Test
    fun `lists a team's active services ordered by name`() {
        val team = givenTeam("Listed $token")
        val other = givenTeam("Other $token")
        val zulu = service("zulu $token", team)
        val alpha = service("Alpha $token", team)
        listOf(zulu, alpha, service("Beta $token", other)).forEach(store::insert)

        assertEquals(listOf(alpha.id, zulu.id), store.listForTeam(team).map { it.id })
        assertEquals("Listed $token", store.listForTeam(team).first().teamName)
    }

    @Test
    fun `searches by team and by text in the service or team name`() {
        val payments = givenTeam("Payments $token")
        val search = givenTeam("Search $token")
        val checkout = service("Checkout $token", payments)
        val crawler = service("Crawler $token", search)
        val percent = service("100% uptime $token", search)
        listOf(checkout, crawler, percent).forEach(store::insert)

        assertEquals(listOf(percent.id, checkout.id, crawler.id), store.search(null, token).map { it.service.id })
        assertEquals(listOf(percent.id, crawler.id), store.search(search, null).map { it.service.id })
        assertEquals(listOf(crawler.id), store.search(null, "crawler $token".uppercase()).map { it.service.id })
        assertEquals(listOf(checkout.id), store.search(null, "payments $token").map { it.service.id })
        assertEquals(listOf(percent.id), store.search(null, "0% uptime $token").map { it.service.id })
        assertEquals(listOf(checkout.id), store.search(payments, token).map { it.service.id })
        assertEquals(emptyList<ServiceView>(), store.search(payments, "crawler $token"))
    }

    private fun service(
        name: String,
        teamId: UUID,
        description: String = "Description of $name",
        runbookUrl: String? = "https://runbooks.example/${UUID.randomUUID()}",
    ) = Service(UUID.randomUUID(), name, description, teamId, runbookUrl, createdAt, createdAt)
}
