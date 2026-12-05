package com.amina.helloAlert.copilot.domain

/**
 * Renders a playbook command template. Only placeholders (`<name>`, `{{name}}`, `${NAME}`, the syntaxes the
 * knowledge parser recognises) are replaced, in a single pass, and only with values that pass [isSafeValue].
 * Every other character of the template is kept verbatim; a placeholder without a safe value stays visible.
 */
object CommandTemplate {
    const val MAX_VALUE_LENGTH = 200

    private val PLACEHOLDER =
        Regex("<([A-Za-z_][A-Za-z0-9_.-]*)>|\\{\\{\\s*([A-Za-z_][A-Za-z0-9_.-]*)\\s*\\}\\}|\\$\\{([A-Za-z_][A-Za-z0-9_]*)\\}")
    private val SAFE_VALUE = Regex("^[A-Za-z0-9._:/@=,+-]{1,$MAX_VALUE_LENGTH}$")

    data class Rendered(
        val text: String,
        /** The placeholder values that were substituted. */
        val filled: Map<String, String>,
        /** Placeholders left visible (no value, or an unsafe one), in template order. */
        val unfilled: List<String>,
    )

    /**
     * A value may contain only `A-Z a-z 0-9 . _ : / @ = , + -`, 1–200 characters, and must not start with `-`
     * (so it cannot turn into a command-line option).
     */
    fun isSafeValue(value: String): Boolean = SAFE_VALUE.matches(value) && !value.startsWith("-")

    /** Distinct placeholder names in order of first appearance. */
    fun placeholders(template: String): List<String> =
        PLACEHOLDER
            .findAll(template)
            .map(::nameOf)
            .distinct()
            .toList()

    fun render(
        template: String,
        values: Map<String, String>,
    ): Rendered {
        val safe = values.filterValues(::isSafeValue)
        val text = PLACEHOLDER.replace(template) { match -> safe[nameOf(match)] ?: match.value }
        val names = placeholders(template)
        return Rendered(text, names.filter { it in safe }.associateWith { safe.getValue(it) }, names.filterNot { it in safe })
    }

    private fun nameOf(match: MatchResult): String = match.groupValues.drop(1).first(String::isNotEmpty)
}
