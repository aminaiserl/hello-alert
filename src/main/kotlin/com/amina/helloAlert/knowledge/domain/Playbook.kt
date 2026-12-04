package com.amina.helloAlert.knowledge.domain

import java.time.Instant
import java.util.UUID

/**
 * A team-owned Markdown playbook. There is exactly one current version: editing overwrites it.
 * [serviceIds] tag services of the same team.
 */
data class Playbook(
    val id: UUID,
    val teamId: UUID,
    val title: String,
    val markdown: String,
    val serviceIds: Set<UUID>,
    val createdAt: Instant,
    val updatedAt: Instant,
)

/** Normalization and validation rules for playbook content. Problems are returned as messages, null when valid. */
object PlaybookRules {
    const val MAX_TITLE_LENGTH = 200
    const val MAX_MARKDOWN_BYTES = 1_048_576
    const val MAX_SERVICE_TAGS = 50

    fun normalizeTitle(raw: String): String = raw.trim()

    fun titleProblem(title: String): String? =
        when {
            title.isEmpty() -> "A playbook title is required"
            title.length > MAX_TITLE_LENGTH -> "A playbook title has at most $MAX_TITLE_LENGTH characters"
            else -> null
        }

    fun markdownProblem(markdown: String): String? =
        when {
            markdown.isBlank() -> "A playbook needs Markdown content"
            markdown.toByteArray(Charsets.UTF_8).size > MAX_MARKDOWN_BYTES -> "A playbook has at most 1 MB of Markdown"
            else -> null
        }

    fun serviceTagsProblem(serviceIds: Set<UUID>): String? =
        if (serviceIds.size > MAX_SERVICE_TAGS) "A playbook has at most $MAX_SERVICE_TAGS service tags" else null
}
