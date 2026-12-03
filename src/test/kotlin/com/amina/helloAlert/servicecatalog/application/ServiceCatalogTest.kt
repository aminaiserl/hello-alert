package com.amina.helloAlert.servicecatalog.application

import com.amina.helloAlert.identity.application.Actor
import com.amina.helloAlert.identity.application.AdministratorRequired
import com.amina.helloAlert.identity.application.NotATeamOwner
import com.amina.helloAlert.identity.application.TeamAuthorization
import com.amina.helloAlert.identity.application.TeamNotFound
import com.amina.helloAlert.identity.application.TeamRole
import com.amina.helloAlert.identity.infrastructure.InMemoryTeamAccess
import com.amina.helloAlert.servicecatalog.infrastructure.InMemoryServices
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import java.util.UUID

class ServiceCatalogTest {
    private var now = Instant.parse("2026-12-03T10:00:00Z")
    private val clock =
        object : Clock() {
            override fun getZone() = ZoneOffset.UTC

            override fun withZone(zone: java.time.ZoneId?) = this

            override fun instant() = now
        }
    private val teamAccess = InMemoryTeamAccess()
    private val teamNames = mutableMapOf<UUID, String>()
    private val store = InMemoryServices { teamNames[it] }
    private val catalog = ServiceCatalog(store, TeamAuthorization(teamAccess), teamAccess, clock)

    private val payments = team("Payments")
    private val search = team("Search")
    private val paymentsOwner = actor(teamAccess.addMember(payments, TeamRole.OWNER))
    private val paymentsResponder = actor(teamAccess.addMember(payments, TeamRole.RESPONDER))
    private val searchOwner = actor(teamAccess.addMember(search, TeamRole.OWNER))
    private val outsider = actor(UUID.randomUUID())
    private val admin = actor(UUID.randomUUID(), isAdmin = true)

    @Test
    fun `an owner creates a service for their team with trimmed details`() {
        val created =
            catalog.create(
                paymentsOwner,
                payments,
                ServiceDraft(" Checkout API ", " Takes payments ", " https://runbooks.example/checkout "),
            )

        assertEquals("Checkout API", created.service.name)
        assertEquals("Takes payments", created.service.description)
        assertEquals("https://runbooks.example/checkout", created.service.runbookUrl)
        assertEquals(payments, created.service.teamId)
        assertEquals("Payments", created.teamName)
        assertEquals(now, created.service.createdAt)
        assertEquals(now, created.service.updatedAt)
        assertEquals(created, catalog.get(outsider, created.service.id))
    }

    @Test
    fun `a blank runbook link is stored as none`() {
        val created = catalog.create(paymentsOwner, payments, ServiceDraft("Ledger", "", "  "))

        assertNull(created.service.runbookUrl)
    }

    @Test
    fun `the administrator creates services for any team`() {
        val created = catalog.create(admin, search, ServiceDraft("Indexer", "Builds the index", null))

        assertEquals(search, created.service.teamId)
    }

    @Test
    fun `only the team owner or administrator creates services`() {
        assertThrows<NotATeamOwner> { catalog.create(paymentsResponder, payments, ServiceDraft("A", "", null)) }
        assertThrows<NotATeamOwner> { catalog.create(searchOwner, payments, ServiceDraft("A", "", null)) }
        assertThrows<TeamNotFound> { catalog.create(admin, UUID.randomUUID(), ServiceDraft("A", "", null)) }
    }

    @Test
    fun `rejects invalid service details`() {
        listOf(
            ServiceDraft(" ", "", null),
            ServiceDraft("x".repeat(101), "", null),
            ServiceDraft("Name", "x".repeat(2001), null),
            ServiceDraft("Name", "", "not a url"),
            ServiceDraft("Name", "", "ftp://example.com/runbook"),
            ServiceDraft("Name", "", "https://" + "x".repeat(2000)),
        ).forEach { draft ->
            val error = assertThrows<InvalidService> { catalog.create(paymentsOwner, payments, draft) }
            assertEquals("INVALID_SERVICE", error.code)
        }
    }

    @Test
    fun `names are unique case-insensitively among active services`() {
        catalog.create(paymentsOwner, payments, ServiceDraft("Gateway", "", null))

        val error = assertThrows<ServiceNameTaken> { catalog.create(searchOwner, search, ServiceDraft(" gateway ", "", null)) }

        assertEquals("SERVICE_NAME_TAKEN", error.code)
    }

    @Test
    fun `an owner edits their service`() {
        val created = catalog.create(paymentsOwner, payments, ServiceDraft("Billing", "Old", "https://old.example"))
        now = now.plusSeconds(60)

        val updated = catalog.update(paymentsOwner, created.service.id, ServiceChanges(name = "Billing v2", description = "New"))

        assertEquals("Billing v2", updated.service.name)
        assertEquals("New", updated.service.description)
        assertEquals("https://old.example", updated.service.runbookUrl)
        assertEquals(created.service.createdAt, updated.service.createdAt)
        assertEquals(now, updated.service.updatedAt)
        assertEquals(updated, catalog.get(outsider, created.service.id))
    }

    @Test
    fun `an empty runbook link in an edit clears it`() {
        val created = catalog.create(paymentsOwner, payments, ServiceDraft("Refunds", "", "https://old.example"))

        val updated = catalog.update(paymentsOwner, created.service.id, ServiceChanges(runbookUrl = ""))

        assertNull(updated.service.runbookUrl)
        assertEquals("Refunds", updated.service.name)
    }

    @Test
    fun `edits are validated and keep names unique`() {
        val first = catalog.create(paymentsOwner, payments, ServiceDraft("Alpha", "", null))
        catalog.create(paymentsOwner, payments, ServiceDraft("Beta", "", null))

        assertThrows<InvalidService> { catalog.update(paymentsOwner, first.service.id, ServiceChanges(name = " ")) }
        assertThrows<ServiceNameTaken> { catalog.update(paymentsOwner, first.service.id, ServiceChanges(name = "BETA")) }
        assertEquals("Alpha-renamed", catalog.update(paymentsOwner, first.service.id, ServiceChanges(name = "Alpha-renamed")).service.name)
        assertEquals("alpha-RENAMED", catalog.update(paymentsOwner, first.service.id, ServiceChanges(name = "alpha-RENAMED")).service.name)
    }

    @Test
    fun `only the owning team's owner or administrator edits or archives a service`() {
        val created = catalog.create(paymentsOwner, payments, ServiceDraft("Wallet", "", null))
        val id = created.service.id

        assertThrows<NotATeamOwner> { catalog.update(paymentsResponder, id, ServiceChanges(name = "X")) }
        assertThrows<NotATeamOwner> { catalog.update(searchOwner, id, ServiceChanges(name = "X")) }
        assertThrows<NotATeamOwner> { catalog.archive(outsider, id) }
        assertEquals("Wallet admin", catalog.update(admin, id, ServiceChanges(name = "Wallet admin")).service.name)
    }

    @Test
    fun `archiving hides a service and frees its name`() {
        val created = catalog.create(paymentsOwner, payments, ServiceDraft("Legacy", "", null))

        catalog.archive(paymentsOwner, created.service.id)

        assertThrows<ServiceNotFound> { catalog.get(outsider, created.service.id) }
        assertThrows<ServiceNotFound> { catalog.archive(paymentsOwner, created.service.id) }
        assertThrows<ServiceNotFound> { catalog.update(paymentsOwner, created.service.id, ServiceChanges(name = "X")) }
        assertEquals(emptyList<ServiceView>(), catalog.list(outsider, payments, null))
        catalog.create(paymentsOwner, payments, ServiceDraft("legacy", "", null))
    }

    @Test
    fun `unknown services are not found`() {
        val error = assertThrows<ServiceNotFound> { catalog.get(outsider, UUID.randomUUID()) }

        assertEquals("SERVICE_NOT_FOUND", error.code)
    }

    @Test
    fun `everyone lists active services filtered by team and text`() {
        catalog.create(paymentsOwner, payments, ServiceDraft("Checkout", "", null))
        catalog.create(paymentsOwner, payments, ServiceDraft("Card vault", "", null))
        catalog.create(searchOwner, search, ServiceDraft("Crawler", "", null))

        assertEquals(listOf("Card vault", "Checkout", "Crawler"), catalog.list(outsider, null, null).map { it.service.name })
        assertEquals(listOf("Card vault", "Checkout"), catalog.list(outsider, payments, null).map { it.service.name })
        assertEquals(listOf("Crawler"), catalog.list(outsider, null, " CRAWL ").map { it.service.name })
        assertEquals(listOf("Card vault", "Checkout"), catalog.list(outsider, payments, "c").map { it.service.name })
        assertEquals(listOf("Crawler"), catalog.list(outsider, null, "search").map { it.service.name })
    }

    @Test
    fun `only the administrator reassigns a service to another team`() {
        val created = catalog.create(paymentsOwner, payments, ServiceDraft("Fraud", "", null))
        now = now.plusSeconds(60)

        assertThrows<AdministratorRequired> { catalog.reassign(paymentsOwner, created.service.id, search) }
        assertThrows<TeamNotFound> { catalog.reassign(admin, created.service.id, UUID.randomUUID()) }
        assertThrows<ServiceNotFound> { catalog.reassign(admin, UUID.randomUUID(), search) }

        val moved = catalog.reassign(admin, created.service.id, search)

        assertEquals(search, moved.service.teamId)
        assertEquals("Search", moved.teamName)
        assertEquals(now, moved.service.updatedAt)
        assertThrows<NotATeamOwner> { catalog.update(paymentsOwner, created.service.id, ServiceChanges(name = "X")) }
        assertEquals("Fraud 2", catalog.update(searchOwner, created.service.id, ServiceChanges(name = "Fraud 2")).service.name)
    }

    private fun team(name: String): UUID = teamAccess.addTeam(name = name).also { teamNames[it] = name }

    private fun actor(
        userId: UUID,
        isAdmin: Boolean = false,
    ) = Actor(userId, "$userId@example.com", "User", isAdmin)
}
