package com.amina.helloAlert.incidents.infrastructure

import com.amina.helloAlert.incidents.application.IncidentReader
import com.amina.helloAlert.incidents.application.IncidentStatus
import com.amina.helloAlert.incidents.application.IncidentTimeline
import com.amina.helloAlert.incidents.application.IncidentTimelineService
import com.amina.helloAlert.incidents.application.IncidentView
import com.amina.helloAlert.incidents.application.LinkedAlert
import java.time.Instant
import java.util.UUID

/**
 * In-memory [IncidentReader] and [IncidentTimeline] for unit tests of other modules (copilot, postmortem).
 * Seed incidents with [put] or [add]; the timeline behaves like production (validation, ordering) and every
 * event it would publish is collected in [events].
 */
class InMemoryIncidents private constructor(
    private val views: MutableMap<UUID, IncidentView>,
    private val published: MutableList<Any>,
) : IncidentReader,
    IncidentTimeline by IncidentTimelineService(
        { synchronized(views) { views[it]?.teamId } },
        InMemoryTimelineStore(),
        { synchronized(published) { published += it } },
        DirectIncidentTransactions(),
    ) {
    constructor() : this(mutableMapOf(), mutableListOf())

    /** Events published so far (e.g. `IncidentTimelineChanged`), oldest first. */
    val events: List<Any> get() = synchronized(published) { published.toList() }

    override fun get(incidentId: UUID): IncidentView? = synchronized(views) { views[incidentId] }

    fun put(view: IncidentView): IncidentView = synchronized(views) { view.also { views[it.id] = it } }

    /** Seeds an incident with one linked alert and returns it. */
    fun add(
        teamId: UUID,
        title: String = "Checkout is down",
        status: IncidentStatus = IncidentStatus.INVESTIGATING,
        severity: Int = 2,
        serviceId: UUID = UUID.randomUUID(),
        openedAt: Instant = Instant.parse("2026-12-04T10:00:00Z"),
    ): IncidentView {
        val alert = LinkedAlert(UUID.randomUUID(), title, "", serviceId, severity, openedAt)
        val number = synchronized(views) { views.values.count { it.teamId == teamId } + 1L }
        return put(
            IncidentView(
                UUID.randomUUID(),
                teamId,
                number,
                title,
                status,
                severity,
                null,
                setOf(serviceId),
                listOf(alert),
                openedAt,
                null,
                null,
            ),
        )
    }
}
