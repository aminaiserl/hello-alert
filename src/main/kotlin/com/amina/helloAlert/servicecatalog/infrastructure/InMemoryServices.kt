package com.amina.helloAlert.servicecatalog.infrastructure

import com.amina.helloAlert.servicecatalog.application.ServiceInfo
import com.amina.helloAlert.servicecatalog.application.ServiceNameTaken
import com.amina.helloAlert.servicecatalog.application.ServiceStore
import com.amina.helloAlert.servicecatalog.application.ServiceView
import com.amina.helloAlert.servicecatalog.domain.Service
import java.time.Instant
import java.util.Locale
import java.util.UUID

/**
 * In-memory [ServiceStore] for fast unit tests in any module. [teamName] resolves the name of an
 * existing team (null hides the team's services, like a missing or deleted team in the database).
 */
class InMemoryServices(
    private val teamName: (UUID) -> String?,
) : ServiceStore {
    private val services = linkedMapOf<UUID, Service>()

    override fun find(serviceId: UUID): ServiceInfo? = get(serviceId)?.toInfo()

    override fun listForTeam(teamId: UUID): List<ServiceInfo> = search(teamId, null).map(ServiceView::toInfo)

    override fun insert(service: Service): Unit =
        synchronized(this) {
            requireNameFree(service)
            services[service.id] = service
        }

    override fun update(service: Service): Boolean =
        synchronized(this) {
            if (!services.containsKey(service.id)) return false
            requireNameFree(service)
            services[service.id] = service
            true
        }

    override fun get(serviceId: UUID): ServiceView? = synchronized(this) { services[serviceId]?.let(::view) }

    override fun archive(
        serviceId: UUID,
        at: Instant,
    ): Boolean = synchronized(this) { services.remove(serviceId) != null }

    override fun search(
        teamId: UUID?,
        query: String?,
    ): List<ServiceView> =
        synchronized(this) {
            val needle = query?.lowercase(Locale.ROOT)
            services.values
                .filter { teamId == null || it.teamId == teamId }
                .mapNotNull(::view)
                .filter {
                    needle == null ||
                        it.service.name
                            .lowercase(Locale.ROOT)
                            .contains(needle) ||
                        it.teamName.lowercase(Locale.ROOT).contains(needle)
                }.sortedWith(compareBy({ it.service.name.lowercase(Locale.ROOT) }, { it.service.id }))
        }

    private fun view(service: Service): ServiceView? = teamName(service.teamId)?.let { ServiceView(service, it) }

    private fun requireNameFree(service: Service) {
        val key = service.name.lowercase(Locale.ROOT)
        if (services.values.any { it.id != service.id && it.name.lowercase(Locale.ROOT) == key }) throw ServiceNameTaken()
    }
}
