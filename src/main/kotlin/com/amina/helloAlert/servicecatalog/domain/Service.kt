package com.amina.helloAlert.servicecatalog.domain

import java.net.URI
import java.time.Instant
import java.util.UUID

/**
 * A team-owned service that alerts are reported against. Exactly one team owns it; reassigning it
 * only changes where future alerts are routed (existing alerts and incidents keep their team).
 */
data class Service(
    val id: UUID,
    val name: String,
    val description: String,
    val teamId: UUID,
    val runbookUrl: String?,
    val createdAt: Instant,
    val updatedAt: Instant,
)

/** Normalization and validation rules for service details. Returns an error message, or null when valid. */
object ServiceRules {
    const val MAX_NAME_LENGTH = 100
    const val MAX_DESCRIPTION_LENGTH = 2000
    const val MAX_RUNBOOK_URL_LENGTH = 2000

    fun normalizeName(raw: String): String = raw.trim()

    fun normalizeDescription(raw: String?): String = raw?.trim().orEmpty()

    /** A blank link means "no runbook". */
    fun normalizeRunbookUrl(raw: String?): String? = raw?.trim()?.takeIf(String::isNotEmpty)

    fun nameProblem(name: String): String? =
        when {
            name.isEmpty() -> "A service name is required"
            name.length > MAX_NAME_LENGTH -> "A service name has at most $MAX_NAME_LENGTH characters"
            else -> null
        }

    fun descriptionProblem(description: String): String? =
        if (description.length > MAX_DESCRIPTION_LENGTH) "A description has at most $MAX_DESCRIPTION_LENGTH characters" else null

    fun runbookUrlProblem(url: String?): String? {
        if (url == null) return null
        if (url.length > MAX_RUNBOOK_URL_LENGTH) return "A runbook link has at most $MAX_RUNBOOK_URL_LENGTH characters"
        val uri = runCatching { URI(url) }.getOrNull()
        val scheme = uri?.scheme?.lowercase()
        return if (uri == null || (scheme != "http" && scheme != "https") || uri.host.isNullOrEmpty()) {
            "A runbook link must be an absolute http(s) URL"
        } else {
            null
        }
    }
}
