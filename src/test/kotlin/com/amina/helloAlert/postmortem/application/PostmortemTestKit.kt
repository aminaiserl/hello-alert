package com.amina.helloAlert.postmortem.application

import com.amina.helloAlert.identity.application.Actor
import com.amina.helloAlert.identity.application.TeamAuthorization
import com.amina.helloAlert.identity.application.TeamRole
import com.amina.helloAlert.identity.infrastructure.InMemoryTeamAccess
import com.amina.helloAlert.identity.infrastructure.InMemoryUsers
import com.amina.helloAlert.incidents.application.IncidentView
import com.amina.helloAlert.incidents.infrastructure.InMemoryIncidents
import com.amina.helloAlert.integrations.llm.ChatModel
import com.amina.helloAlert.integrations.llm.ChatRequest
import com.amina.helloAlert.integrations.llm.ChatResult
import com.amina.helloAlert.integrations.llm.LlmUnavailable
import com.amina.helloAlert.knowledge.application.KnowledgeIndexer
import com.amina.helloAlert.knowledge.application.SourceType
import com.amina.helloAlert.postmortem.infrastructure.DirectPostmortemTransactions
import com.amina.helloAlert.postmortem.infrastructure.InMemoryPostmortemStore
import com.amina.helloAlert.postmortem.infrastructure.InMemoryRegenerationQueue
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.UUID

/** A fake [ChatModel]: answers with [respond] (default: unavailable) and records every request. */
class FakeChatModel(
    var respond: (ChatRequest) -> String = { throw LlmUnavailable("not configured in this test") },
) : ChatModel {
    override val modelId = "fake"
    val requests = mutableListOf<ChatRequest>()

    override fun complete(request: ChatRequest): ChatResult {
        requests += request
        return ChatResult(respond(request), modelId, null, null)
    }
}

/** Records what would be indexed for retrieval. */
class RecordingIndexer : KnowledgeIndexer {
    data class Indexed(
        val teamId: UUID,
        val sourceType: SourceType,
        val sourceId: UUID,
        val title: String,
        val markdown: String,
        val serviceIds: Set<UUID>,
    )

    val indexed = mutableListOf<Indexed>()

    override fun index(
        teamId: UUID,
        sourceType: SourceType,
        sourceId: UUID,
        title: String,
        markdown: String,
        serviceIds: Set<UUID>,
    ) {
        indexed += Indexed(teamId, sourceType, sourceId, title, markdown, serviceIds)
    }

    override fun remove(
        sourceType: SourceType,
        sourceId: UUID,
    ) {
        indexed.removeIf { it.sourceType == sourceType && it.sourceId == sourceId }
    }
}

/** Wires the postmortem module over in-memory adapters, with a controllable clock and a fake LLM. */
class PostmortemTestKit {
    var now: Instant = Instant.parse("2026-12-04T12:00:00Z")
    val clock =
        object : Clock() {
            override fun getZone() = ZoneOffset.UTC

            override fun withZone(zone: ZoneId?) = this

            override fun instant() = now
        }
    val teamAccess = InMemoryTeamAccess()
    val users = InMemoryUsers(teamAccess)
    val incidents = InMemoryIncidents()
    val store = InMemoryPostmortemStore()
    val queue = InMemoryRegenerationQueue()
    val chat = FakeChatModel()
    val indexer = RecordingIndexer()
    val settings = RegenerationSettings(debounce = Duration.ofSeconds(10), lease = Duration.ofMinutes(5), batchSize = 10)
    val drafting =
        PostmortemDrafting(store, queue, incidents, incidents, users, chat, DirectPostmortemTransactions(), clock, settings)
    val postmortems =
        Postmortems(
            drafting,
            store,
            incidents,
            incidents,
            teamAccess,
            users,
            TeamAuthorization(teamAccess),
            indexer,
            DirectPostmortemTransactions(),
            clock,
        )

    fun team(name: String = "Payments"): UUID = teamAccess.addTeam(name = name)

    fun member(
        teamId: UUID,
        name: String,
        role: TeamRole = TeamRole.RESPONDER,
    ): Actor {
        val id = users.add("${UUID.randomUUID()}@example.com", name)
        teamAccess.addMember(teamId, role, userId = id, fullName = name)
        return Actor(id, "$id@example.com", name, false)
    }

    val admin = Actor(UUID.randomUUID(), "admin", "Admin", true)

    fun incident(
        teamId: UUID,
        commander: Actor?,
        title: String = "Checkout is down",
    ): IncidentView {
        val seeded = incidents.add(teamId, title = title)
        return incidents.put(seeded.copy(commanderId = commander?.userId))
    }
}
