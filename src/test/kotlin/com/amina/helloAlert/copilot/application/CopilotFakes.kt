package com.amina.helloAlert.copilot.application

import com.amina.helloAlert.integrations.llm.ChatModel
import com.amina.helloAlert.integrations.llm.ChatRequest
import com.amina.helloAlert.integrations.llm.ChatResult
import com.amina.helloAlert.integrations.llm.LlmUnavailable
import com.amina.helloAlert.knowledge.application.KnowledgeHit
import com.amina.helloAlert.knowledge.application.KnowledgeRetriever
import com.amina.helloAlert.knowledge.application.PlaybookCatalog
import com.amina.helloAlert.knowledge.application.PlaybookDocument
import com.amina.helloAlert.knowledge.application.PlaybookMarkdown
import com.amina.helloAlert.knowledge.application.SourceType
import java.time.Instant
import java.util.UUID

/**
 * Playbooks parsed with the real knowledge parser (so section and command ids match production) plus a
 * retriever that returns every section of the team's playbooks (or the scripted [hits]) in insertion order.
 * [searches] records the playbook (and unfiltered) searches only.
 */
class FakeKnowledge :
    PlaybookCatalog,
    KnowledgeRetriever {
    private val playbooks = linkedMapOf<UUID, PlaybookDocument>()
    val searches = mutableListOf<Triple<UUID, String, UUID?>>()
    var hits: List<KnowledgeHit>? = null

    fun add(
        teamId: UUID,
        markdown: String,
        title: String = "Checkout runbook",
    ): PlaybookDocument =
        PlaybookDocument(UUID.randomUUID(), teamId, title, emptySet(), PlaybookMarkdown.parse(markdown), Instant.EPOCH)
            .also { playbooks[it.id] = it }

    fun archive(playbookId: UUID) {
        playbooks.remove(playbookId)
    }

    override fun get(playbookId: UUID): PlaybookDocument? = playbooks[playbookId]

    override fun listForTeam(
        teamId: UUID,
        serviceId: UUID?,
    ): List<PlaybookDocument> = playbooks.values.filter { it.teamId == teamId }

    override fun search(
        teamId: UUID,
        query: String,
        limit: Int,
        serviceId: UUID?,
        sourceType: SourceType?,
    ): List<KnowledgeHit> {
        if (sourceType != SourceType.POSTMORTEM) searches += Triple(teamId, query, serviceId)
        val scripted = hits
        if (scripted != null) return scripted.filter { sourceType == null || it.sourceType == sourceType }.take(limit)
        if (sourceType == SourceType.POSTMORTEM) return emptyList()
        return listForTeam(teamId)
            .flatMap { doc ->
                doc.sections.map { KnowledgeHit(SourceType.PLAYBOOK, doc.id, doc.title, it.id, it.heading, it.markdown, 1.0) }
            }.take(limit)
    }
}

/** A [ChatModel] that answers with scripted responses in order and records every request. */
class ScriptedChatModel(
    private vararg val responses: () -> String,
) : ChatModel {
    override val modelId = "scripted:test"
    val requests = mutableListOf<ChatRequest>()

    override fun complete(request: ChatRequest): ChatResult {
        requests += request
        val next = responses.getOrNull(requests.size - 1) ?: throw LlmUnavailable("No scripted response left")
        return ChatResult(next(), modelId, null, null)
    }

    companion object {
        fun answering(vararg json: String) = ScriptedChatModel(*json.map { { it } }.toTypedArray())

        fun unavailable() = ScriptedChatModel({ throw LlmUnavailable("down") })
    }
}

const val RUNBOOK =
    """# Checkout runbook

Read this first.

## Restart the API

Restart the deployment.

```bash
kubectl -n <namespace> rollout restart deploy/{{ deployment }}
```

```bash
kubectl -n <namespace> rollout status deploy/{{ deployment }}
```

## Check the database

```sql
SELECT count(*) FROM pg_stat_activity;
```

## Escalate

Call the database team.
"""
