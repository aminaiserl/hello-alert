package com.amina.helloAlert.knowledge.application

import com.amina.helloAlert.identity.application.Actor
import com.amina.helloAlert.identity.application.NotATeamMember
import com.amina.helloAlert.identity.application.NotATeamOwner
import com.amina.helloAlert.identity.application.TeamAuthorization
import com.amina.helloAlert.identity.application.TeamNotFound
import com.amina.helloAlert.identity.application.TeamRole
import com.amina.helloAlert.identity.infrastructure.InMemoryTeamAccess
import com.amina.helloAlert.integrations.llm.EmbeddingModel
import com.amina.helloAlert.integrations.llm.HashingEmbeddingModel
import com.amina.helloAlert.integrations.llm.LlmUnavailable
import com.amina.helloAlert.knowledge.infrastructure.DirectKnowledgeTransactions
import com.amina.helloAlert.knowledge.infrastructure.InMemoryKnowledgeIndex
import com.amina.helloAlert.knowledge.infrastructure.InMemoryPlaybooks
import com.amina.helloAlert.servicecatalog.domain.Service
import com.amina.helloAlert.servicecatalog.infrastructure.InMemoryServices
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.UUID

class PlaybookLibraryTest {
    private var now = Instant.parse("2026-12-03T10:00:00Z")
    private val clock =
        object : Clock() {
            override fun getZone() = ZoneOffset.UTC

            override fun withZone(zone: ZoneId?) = this

            override fun instant() = now
        }
    private val teamAccess = InMemoryTeamAccess()
    private val services = InMemoryServices { "Team $it" }
    private val store = InMemoryPlaybooks()
    private val index = InMemoryKnowledgeIndex()
    private var embeddingsDown = false
    private val embeddings =
        object : EmbeddingModel {
            private val delegate = HashingEmbeddingModel()
            override val modelId = "test"
            override val dimensions = 1536

            override fun embed(texts: List<String>): List<FloatArray> =
                if (embeddingsDown) throw LlmUnavailable("down") else delegate.embed(texts)
        }
    private val knowledge = KnowledgeBase(index, embeddings)
    private val library =
        PlaybookLibrary(store, index, knowledge, services, TeamAuthorization(teamAccess), DirectKnowledgeTransactions(), clock)
    private val catalog = StoredPlaybookCatalog(store)

    private val payments = teamAccess.addTeam(name = "Payments")
    private val search = teamAccess.addTeam(name = "Search")
    private val owner = actor(teamAccess.addMember(payments, TeamRole.OWNER))
    private val responder = actor(teamAccess.addMember(payments, TeamRole.RESPONDER))
    private val searchOwner = actor(teamAccess.addMember(search, TeamRole.OWNER))
    private val admin = actor(UUID.randomUUID(), isAdmin = true)
    private val checkout = service(payments, "Checkout")
    private val ledger = service(payments, "Ledger")
    private val crawler = service(search, "Crawler")

    private val markdown =
        """
        # Restart checkout
        ```bash
        kubectl rollout restart deploy/<deployment>
        ```
        """.trimIndent()

    @Test
    fun `an owner creates a playbook that is parsed, tagged and searchable`() {
        val created = library.create(owner, payments, PlaybookDraft("  Checkout API  ", markdown, setOf(checkout)))

        assertEquals("Checkout API", created.title)
        assertEquals(payments, created.teamId)
        assertEquals(setOf(checkout), created.serviceIds)
        assertEquals(now, created.createdAt)
        val document = catalog.get(created.id)!!
        assertEquals("Restart checkout", document.sections.single().heading)
        assertEquals(
            listOf("deployment"),
            document.sections
                .single()
                .commands
                .single()
                .placeholders,
        )
        val hit = library.search(responder, payments, KnowledgeQuery("restart checkout")).first()
        assertEquals(SourceType.PLAYBOOK, hit.sourceType)
        assertEquals(created.id, hit.sourceId)
        assertEquals("s1", hit.sectionId)
    }

    @Test
    fun `only the owner or administrator manages playbooks`() {
        assertThrows<NotATeamOwner> { library.create(responder, payments, PlaybookDraft("T", markdown, emptySet())) }
        assertThrows<NotATeamOwner> { library.create(searchOwner, payments, PlaybookDraft("T", markdown, emptySet())) }
        assertThrows<TeamNotFound> { library.create(admin, UUID.randomUUID(), PlaybookDraft("T", markdown, emptySet())) }
        val created = library.create(admin, payments, PlaybookDraft("By admin", markdown, emptySet()))
        assertThrows<NotATeamOwner> { library.update(responder, created.id, PlaybookDraft("X", markdown, emptySet())) }
        assertThrows<NotATeamOwner> { library.archive(responder, created.id) }
    }

    @Test
    fun `rejects invalid playbooks`() {
        listOf(
            PlaybookDraft(" ", markdown, emptySet()),
            PlaybookDraft("x".repeat(201), markdown, emptySet()),
            PlaybookDraft("Title", " \n ", emptySet()),
            PlaybookDraft("Title", "a".repeat(1_048_577), emptySet()),
            PlaybookDraft("Title", markdown, setOf(crawler)),
            PlaybookDraft("Title", markdown, setOf(UUID.randomUUID())),
        ).forEach { draft ->
            val error = assertThrows<InvalidPlaybook> { library.create(owner, payments, draft) }
            assertEquals("INVALID_PLAYBOOK", error.code)
        }
        assertEquals(emptyList<Any>(), library.list(owner, payments, null))
    }

    @Test
    fun `accepts Markdown of exactly 1 MB`() {
        library.create(owner, payments, PlaybookDraft("Big", "a".repeat(1_048_576), emptySet()))
    }

    @Test
    fun `editing overwrites the playbook and re-indexes it`() {
        val created = library.create(owner, payments, PlaybookDraft("Checkout", "# Zebra\nzebra steps", setOf(checkout)))
        now = now.plusSeconds(60)

        val updated = library.update(owner, created.id, PlaybookDraft("Checkout v2", "# Giraffe\ngiraffe steps", setOf(ledger)))

        assertEquals("Checkout v2", updated.title)
        assertEquals(setOf(ledger), updated.serviceIds)
        assertEquals(created.createdAt, updated.createdAt)
        assertEquals(now, updated.updatedAt)
        assertEquals(updated, library.get(responder, created.id))
        assertEquals(emptyList<KnowledgeHit>(), library.search(owner, payments, KnowledgeQuery("zebra")))
        assertEquals("Checkout v2", library.search(owner, payments, KnowledgeQuery("giraffe")).single().sourceTitle)
    }

    @Test
    fun `archiving hides the playbook everywhere`() {
        val created = library.create(owner, payments, PlaybookDraft("Old", "# Walrus\nwalrus", emptySet()))

        library.archive(owner, created.id)

        assertThrows<PlaybookNotFound> { library.get(owner, created.id) }
        assertThrows<PlaybookNotFound> { library.archive(owner, created.id) }
        assertThrows<PlaybookNotFound> { library.update(owner, created.id, PlaybookDraft("X", markdown, emptySet())) }
        assertNull(catalog.get(created.id))
        assertEquals(emptyList<KnowledgeHit>(), library.search(owner, payments, KnowledgeQuery("walrus")))
    }

    @Test
    fun `members read playbooks of their team and filter by service`() {
        val tagged = library.create(owner, payments, PlaybookDraft("Tagged", markdown, setOf(checkout)))
        val plain = library.create(owner, payments, PlaybookDraft("Plain", markdown, emptySet()))

        assertEquals(listOf(plain, tagged), library.list(responder, payments, null))
        assertEquals(listOf(tagged), library.list(responder, payments, checkout))
        assertEquals(listOf(tagged.id), catalog.listForTeam(payments, checkout).map { it.id })
        assertEquals(tagged, library.get(responder, tagged.id))
        assertThrows<NotATeamMember> { library.list(searchOwner, payments, null) }
        assertThrows<NotATeamMember> { library.get(searchOwner, tagged.id) }
        assertThrows<PlaybookNotFound> { library.get(owner, UUID.randomUUID()) }
    }

    @Test
    fun `search is for team members and validates its input`() {
        library.create(owner, payments, PlaybookDraft("Checkout", markdown, setOf(checkout)))

        assertThrows<NotATeamMember> { library.search(searchOwner, payments, KnowledgeQuery("restart")) }
        listOf(KnowledgeQuery(" "), KnowledgeQuery("x".repeat(4_001)), KnowledgeQuery("ok", limit = 0), KnowledgeQuery("ok", limit = 51))
            .forEach { query ->
                assertEquals("INVALID_KNOWLEDGE_QUERY", assertThrows<InvalidKnowledgeQuery> { library.search(owner, payments, query) }.code)
            }
        assertEquals(1, library.search(admin, payments, KnowledgeQuery("restart", limit = 1, serviceId = checkout)).size)
    }

    @Test
    fun `saving works while the embedding model is down`() {
        embeddingsDown = true

        val created = library.create(owner, payments, PlaybookDraft("Offline", "# Rotate\nrotate certificates", emptySet()))

        assertEquals(created.id, library.search(owner, payments, KnowledgeQuery("certificates")).single().sourceId)
    }

    private fun service(
        teamId: UUID,
        name: String,
    ): UUID =
        UUID.randomUUID().also {
            services.insert(Service(it, "$name $it", "", teamId, null, now, now))
        }

    private fun actor(
        userId: UUID,
        isAdmin: Boolean = false,
    ) = Actor(userId, "$userId@example.com", "User", isAdmin)
}
