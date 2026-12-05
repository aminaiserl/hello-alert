package com.amina.helloAlert.copilot.domain

/**
 * Best-effort masking of secrets before text leaves the instance (LLM prompts, embedding queries): key/value
 * credentials, bearer tokens, URL passwords, private key blocks, and well-known key formats.
 */
object SecretRedactor {
    const val MASK = "[REDACTED]"

    private val PRIVATE_KEY = Regex("-----BEGIN [A-Z ]*PRIVATE KEY-----[\\s\\S]*?(-----END [A-Z ]*PRIVATE KEY-----|$)")
    private val KEY_VALUE =
        Regex(
            "(?i)\\b([A-Za-z0-9_.-]*(?:password|passwd|pwd|secret|token|api[_-]?key|access[_-]?key|private[_-]?key|credentials?|auth)" +
                "[A-Za-z0-9_.-]*\\s*[:=]\\s*[\"']?)([^\\s\"',;]+)",
        )
    private val BEARER = Regex("(?i)\\b(bearer|basic)\\s+[A-Za-z0-9._~+/=-]{8,}")
    private val URL_PASSWORD = Regex("(://[^/\\s:@]+:)[^@\\s/]+(@)")
    private val KNOWN_KEYS =
        Regex(
            "\\b(?:AKIA[0-9A-Z]{16}|sk-[A-Za-z0-9_-]{16,}|gh[pousr]_[A-Za-z0-9]{20,}|xox[abposr]-[A-Za-z0-9-]{10,}|" +
                "eyJ[A-Za-z0-9_-]{8,}\\.[A-Za-z0-9_-]{8,}\\.[A-Za-z0-9_-]+)",
        )

    fun redact(text: String): String =
        text
            .replace(PRIVATE_KEY, MASK)
            .replace(BEARER) { "${it.groupValues[1]} $MASK" }
            .replace(URL_PASSWORD) { "${it.groupValues[1]}$MASK${it.groupValues[2]}" }
            .replace(KEY_VALUE) { "${it.groupValues[1]}$MASK" }
            .replace(KNOWN_KEYS, MASK)
}
