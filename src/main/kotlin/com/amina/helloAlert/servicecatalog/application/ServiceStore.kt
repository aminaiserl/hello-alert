package com.amina.helloAlert.servicecatalog.application

import com.amina.helloAlert.servicecatalog.domain.Service
import java.time.Instant
import java.util.UUID

/** A service together with the name of its owning team. */
data class ServiceView(
    val service: Service,
    val teamName: String,
) {
    fun toInfo() = ServiceInfo(service.id, service.name, service.teamId, teamName)
}

/** Persistence port of the service catalog. Only active (non-archived) services are visible. */
interface ServiceStore : ServiceDirectory {
    /** Throws [ServiceNameTaken] when an active service already uses the name (case-insensitively). */
    fun insert(service: Service)

    /** Replaces the details of an active service. False if none is active with that id. Throws [ServiceNameTaken]. */
    fun update(service: Service): Boolean

    fun get(serviceId: UUID): ServiceView?

    /** Soft-deletes the service. False if none is active with that id. */
    fun archive(
        serviceId: UUID,
        at: Instant,
    ): Boolean

    /**
     * Active services, optionally of one team, whose name or team name contains [query]
     * (case-insensitive), ordered by name.
     */
    fun search(
        teamId: UUID?,
        query: String?,
    ): List<ServiceView>
}
