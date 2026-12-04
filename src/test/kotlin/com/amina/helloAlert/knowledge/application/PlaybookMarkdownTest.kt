package com.amina.helloAlert.knowledge.application

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class PlaybookMarkdownTest {
    @Test
    fun `splits a document into sections at ATX headings with sequential ids`() {
        val sections =
            PlaybookMarkdown.parse(
                """
                # Payments API
                Overview text.

                ## Restart the API
                Do this.

                ### Verify ###
                Check it.
                """.trimIndent(),
            )

        assertEquals(listOf("s1", "s2", "s3"), sections.map { it.id })
        assertEquals(listOf("Payments API", "Restart the API", "Verify"), sections.map { it.heading })
        assertEquals(listOf(1, 2, 3), sections.map { it.level })
        assertEquals("## Restart the API\nDo this.", sections[1].markdown)
        assertEquals("### Verify ###\nCheck it.", sections[2].markdown)
    }

    @Test
    fun `text before the first heading becomes a preamble section`() {
        val sections = PlaybookMarkdown.parse("Read me first.\n\n# Steps\nGo.")

        assertEquals(2, sections.size)
        assertEquals(PlaybookSection("s1", "", 0, "Read me first.", emptyList()), sections[0])
        assertEquals("s2", sections[1].id)
        assertEquals("Steps", sections[1].heading)
    }

    @Test
    fun `a blank preamble is skipped and an empty document has no sections`() {
        assertEquals(listOf("s1"), PlaybookMarkdown.parse("\n\n# Only\nbody").map { it.id })
        assertEquals(emptyList<PlaybookSection>(), PlaybookMarkdown.parse(""))
        assertEquals(emptyList<PlaybookSection>(), PlaybookMarkdown.parse("  \n\n"))
    }

    @Test
    fun `lines that are not ATX headings stay in the section body`() {
        val sections =
            PlaybookMarkdown.parse(
                """
                # Real
                #hashtag is not a heading
                ####### seven hashes is not a heading
                    # indented code is not a heading
                   ### up to three spaces is a heading
                """.trimIndent(),
            )

        assertEquals(listOf("Real", "up to three spaces is a heading"), sections.map { it.heading })
        assertTrue(sections[0].markdown.contains("#hashtag"))
    }

    @Test
    fun `headings inside backtick and tilde fences are not headings`() {
        val sections =
            PlaybookMarkdown.parse(
                """
                # Logs
                ```bash
                # this is a shell comment
                grep error app.log
                ```
                ~~~
                ## not a heading either
                ~~~
                ## Next
                """.trimIndent(),
            )

        assertEquals(listOf("Logs", "Next"), sections.map { it.heading })
        assertEquals(2, sections[0].commands.size)
    }

    @Test
    fun `a fence closes only with the same character and at least the same length`() {
        val sections =
            PlaybookMarkdown.parse(
                """
                # A
                ````
                ```
                # still code
                ~~~~
                ````
                # B
                """.trimIndent(),
            )

        assertEquals(listOf("A", "B"), sections.map { it.heading })
        assertEquals("```\n# still code\n~~~~", sections[0].commands.single().template)
    }

    @Test
    fun `an unclosed fence runs to the end of the document`() {
        val sections = PlaybookMarkdown.parse("# A\n```sh\necho hi\n# B")

        assertEquals(listOf("A"), sections.map { it.heading })
        assertEquals("echo hi\n# B", sections[0].commands.single().template)
    }

    @Test
    fun `extracts commands with ids, language and exact template text`() {
        val sections =
            PlaybookMarkdown.parse(
                """
                # Restart
                First:
                ```bash title="restart"
                kubectl rollout restart deploy/<deployment> -n {{ namespace }}
                  echo "done"
                ```
                Then:
                ~~~
                curl -fsS ${'$'}{API_URL}/health
                ~~~
                """.trimIndent(),
            )

        val commands = sections.single().commands
        assertEquals(listOf("s1.c1", "s1.c2"), commands.map { it.id })
        assertEquals("bash", commands[0].language)
        assertNull(commands[1].language)
        assertEquals("kubectl rollout restart deploy/<deployment> -n {{ namespace }}\n  echo \"done\"", commands[0].template)
        assertEquals(listOf("deployment", "namespace"), commands[0].placeholders)
        assertEquals(listOf("API_URL"), commands[1].placeholders)
    }

    @Test
    fun `removes the fence indentation from code lines`() {
        val sections = PlaybookMarkdown.parse("# A\n  ```\n  ls\n    pwd\n ```")

        assertEquals(
            "ls\n  pwd",
            sections
                .single()
                .commands
                .single()
                .template,
        )
    }

    @Test
    fun `placeholders are listed once in order of first appearance`() {
        assertEquals(listOf("user", "host", "PORT"), PlaybookMarkdown.placeholders("ssh <user>@<host> -p ${'$'}{PORT} <host> {{user}}"))
        assertEquals(emptyList<String>(), PlaybookMarkdown.placeholders("cat a 2>&1 <<EOF\n$" + "HOME\nEOF"))
    }

    @Test
    fun `skips empty code blocks and numbers commands per section`() {
        val sections = PlaybookMarkdown.parse("# A\n```\n```\n```\nls\n```\n# B\n```\npwd\n```")

        assertEquals(listOf("s1.c1"), sections[0].commands.map { it.id })
        assertEquals(listOf("s2.c1"), sections[1].commands.map { it.id })
    }

    @Test
    fun `normalizes Windows line endings`() {
        val sections = PlaybookMarkdown.parse("# A\r\n```\r\nls\r\n```\r\n")

        assertEquals(
            "ls",
            sections
                .single()
                .commands
                .single()
                .template,
        )
        assertEquals("# A\n```\nls\n```", sections.single().markdown)
    }

    @Test
    fun `a heading with only hashes has an empty title`() {
        val sections = PlaybookMarkdown.parse("#\nbody\n## #\n# C#\n")

        assertEquals(listOf("", "", "C#"), sections.map { it.heading })
    }
}
