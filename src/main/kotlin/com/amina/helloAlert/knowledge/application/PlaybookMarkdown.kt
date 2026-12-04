package com.amina.helloAlert.knowledge.application

/**
 * Deterministic Markdown splitter (no LLM). Sections start at ATX headings (`#` to `######`, at most three
 * spaces of indentation) outside fenced code blocks; text before the first heading is a preamble section.
 * Every fenced code block (``` or ~~~, CommonMark closing rules) becomes a [PlaybookCommand].
 */
object PlaybookMarkdown {
    private val ATX_HEADING = Regex("^ {0,3}(#{1,6})(?:[ \\t]+(.*?))?[ \\t]*$")
    private val CLOSING_SEQUENCE = Regex("(?:^|[ \\t]+)#+$")
    private val FENCE_OPEN = Regex("^( {0,3})(`{3,}|~{3,})(.*)$")
    private val PLACEHOLDER =
        Regex("<([A-Za-z_][A-Za-z0-9_.-]*)>|\\{\\{\\s*([A-Za-z_][A-Za-z0-9_.-]*)\\s*\\}\\}|\\$\\{([A-Za-z_][A-Za-z0-9_]*)\\}")

    fun parse(markdown: String): List<PlaybookSection> {
        val drafts = mutableListOf(SectionDraft(heading = "", level = 0))
        var fence: Fence? = null
        for (line in markdown.replace("\r\n", "\n").replace('\r', '\n').split('\n')) {
            val current = drafts.last()
            val open = fence
            if (open != null) {
                if (open.closedBy(line)) {
                    current.commands += CodeBlock(open.language, open.lines.joinToString("\n"))
                    fence = null
                } else {
                    open.lines += open.stripIndent(line)
                }
                current.lines += line
                continue
            }
            val heading = ATX_HEADING.matchEntire(line)
            if (heading != null) {
                drafts += SectionDraft(headingText(heading.groupValues[2]), heading.groupValues[1].length).also { it.lines += line }
                continue
            }
            fence = Fence.openedBy(line)
            current.lines += line
        }
        fence?.let { drafts.last().commands += CodeBlock(it.language, it.lines.joinToString("\n")) }
        return drafts
            .filter { it.level > 0 || it.lines.any(String::isNotBlank) }
            .mapIndexed { index, draft -> draft.toSection("s${index + 1}") }
    }

    /** Distinct placeholder names in order of first appearance. */
    fun placeholders(template: String): List<String> =
        PLACEHOLDER
            .findAll(template)
            .map { match -> match.groupValues.drop(1).first(String::isNotEmpty) }
            .distinct()
            .toList()

    private fun headingText(raw: String): String = raw.replace(CLOSING_SEQUENCE, "").trim()

    private class SectionDraft(
        val heading: String,
        val level: Int,
    ) {
        val lines = mutableListOf<String>()
        val commands = mutableListOf<CodeBlock>()

        fun toSection(id: String) =
            PlaybookSection(
                id = id,
                heading = heading,
                level = level,
                markdown = lines.dropLastWhile(String::isBlank).dropWhile(String::isBlank).joinToString("\n"),
                commands =
                    commands
                        .filter { it.text.isNotBlank() }
                        .mapIndexed { index, block ->
                            PlaybookCommand("$id.c${index + 1}", block.language, block.text, placeholders(block.text))
                        },
            )
    }

    private data class CodeBlock(
        val language: String?,
        val text: String,
    )

    private class Fence(
        private val indent: Int,
        private val marker: String,
        val language: String?,
    ) {
        val lines = mutableListOf<String>()

        fun closedBy(line: String): Boolean {
            val trimmed = line.trimEnd()
            val leading = trimmed.length - trimmed.trimStart(' ').length
            if (leading > 3) return false
            val rest = trimmed.substring(leading)
            return rest.length >= marker.length && rest.all { it == marker[0] }
        }

        fun stripIndent(line: String): String {
            val spaces = line.takeWhile { it == ' ' }.length
            return line.substring(minOf(spaces, indent))
        }

        companion object {
            fun openedBy(line: String): Fence? {
                val match = FENCE_OPEN.matchEntire(line) ?: return null
                val marker = match.groupValues[2]
                val info = match.groupValues[3].trim()
                if (marker[0] == '`' && info.contains('`')) return null
                return Fence(match.groupValues[1].length, marker, info.split(Regex("\\s+")).first().ifEmpty { null })
            }
        }
    }
}
