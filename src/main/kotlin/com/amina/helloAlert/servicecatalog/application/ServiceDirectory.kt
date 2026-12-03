package com.amina.helloAlert.servicecatalog.application

import java.util.UUID

/**
 * Public servicecatalog API used by other modules (e.g. alerts resolve a service's owning team).
 * Only active (non-archived) services are visible. After an admin reassigns a service, [find]
 * returns the new team, so only future lookups route to it.
 */
interface ServiceDirectory {
    /** The active service with [serviceId], or null if unknown or archived. */
    fun find(serviceId: UUID): ServiceInfo?

    /** The team's active services ordered by name. */
    fun listForTeam(teamId: UUID): List<ServiceInfo>
}

data class ServiceInfo(
    val id: UUID,
    val name: String,
    val teamId: UUID,
    val teamName: String,
)
