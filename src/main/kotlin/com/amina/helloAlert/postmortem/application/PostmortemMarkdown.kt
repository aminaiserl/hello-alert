package com.amina.helloAlert.postmortem.application

import com.amina.helloAlert.postmortem.domain.ApprovalStep
import com.amina.helloAlert.postmortem.domain.Postmortem
import com.amina.helloAlert.postmortem.domain.PostmortemStatus
import com.amina.helloAlert.postmortem.domain.SectionKey
import com.amina.helloAlert.postmortem.domain.SoleApproverReason
import java.util.UUID

/** Renders a postmortem as Markdown, used for the export and for knowledge indexing. */
object PostmortemMarkdown {
    fun render(
        postmortem: Postmortem,
        names: Map<UUID, String>,
    ): String =
        buildString {
            append("# ").append(postmortem.title).append("\n\n")
            if (postmortem.status == PostmortemStatus.APPROVED) {
                append("Status: Approved on ").append(PostmortemComposer.format(postmortem.approvedAt!!))
            } else {
                append("Status: Draft")
            }
            append(" (version ").append(postmortem.version).append(")\n")
            postmortem.sections.forEach { section ->
                append("\n## ").append(section.key.title).append("\n\n")
                val body =
                    if (section.key == SectionKey.FOLLOW_UPS) {
                        section.items.joinToString("\n") { item ->
                            val owner =
                                item.ownerId
                                    ?.let { names[it] ?: it.toString() }
                                    ?.let { " (owner: $it)" }
                                    .orEmpty()
                            "- [ ] ${item.text}$owner"
                        }
                    } else {
                        section.content
                    }
                append(body.ifBlank { "_Not written yet._" }).append("\n")
            }
            if (postmortem.approvals.isNotEmpty()) {
                append("\n## Approvals\n\n")
                postmortem.approvals.forEach {
                    val role = if (it.step == ApprovalStep.RESPONDER) "Incident responder" else "Team owner"
                    append("- ").append(role).append(": ").append(names[it.userId] ?: it.userId.toString())
                    append(", ")
                        .append(PostmortemComposer.format(it.approvedAt))
                        .append(" (version ")
                        .append(it.version)
                        .append(")\n")
                }
                postmortem.soleApproverReason?.let { append("\n").append(soleApproverNote(it)).append("\n") }
            }
        }

    fun soleApproverNote(reason: SoleApproverReason): String =
        when (reason) {
            SoleApproverReason.COMMANDER_IS_OWNER -> "Approved by the team owner alone because the owner was the incident commander."
            SoleApproverReason.NO_OTHER_MEMBER -> "Approved by the team owner alone because the team has no other member."
        }
}
