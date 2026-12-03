package com.amina.helloAlert.servicecatalog.application

import com.amina.helloAlert.identity.application.Actor
import com.amina.helloAlert.identity.application.TeamAccess
import com.amina.helloAlert.identity.application.TeamAuthorization
import com.amina.helloAlert.identity.application.TeamNotFound
import com.amina.helloAlert.servicecatalog.domain.Service
import com.amina.helloAlert.servicecatalog.domain.ServiceRules
import com.amina.helloAlert.shared.api.Conflict
import com.amina.helloAlert.shared.api.NotFound
import com.amina.helloAlert.shared.api.ValidationFailed
import java.time.Clock
import java.util.UUID

data class ServiceDraft(
    val name: String,
    val description: String?,
    val runbookUrl: String?,
)

/** Fields left null keep their value; an empty [runbookUrl] removes the runbook link. */
data class ServiceChanges(
    val name: String? = null,
    val description: String? = null,
    val runbookUrl: String? = null,
)

/**
 * Service catalog use cases. Every authenticated user reads services (reporters pick one for an alert);
 * the owning team's owner or the administrator manages them; only the administrator reassigns them.
 */
class ServiceCatalog(
    private val store: ServiceStore,
    private val authorization: TeamAuthorization,
    private val teamAccess: TeamAccess,
    private val clock: Clock,
) {
    @Suppress("UnusedParameter")
    fun list(
        actor: Actor,
        teamId: UUID?,
        query: String?,
    ): List<ServiceView> = store.search(teamId, query?.trim()?.takeIf(String::isNotEmpty))

    @Suppress("UnusedParameter")
    fun get(
        actor: Actor,
        serviceId: UUID,
    ): ServiceView = store.get(serviceId) ?: throw ServiceNotFound()

    fun create(
        actor: Actor,
        teamId: UUID,
        draft: ServiceDraft,
    ): ServiceView {
        authorization.requireOwner(actor, teamId)
        val now = clock.instant()
        val service =
            validated(
                Service(
                    id = UUID.randomUUID(),
                    name = ServiceRules.normalizeName(draft.name),
                    description = ServiceRules.normalizeDescription(draft.description),
                    teamId = teamId,
                    runbookUrl = ServiceRules.normalizeRunbookUrl(draft.runbookUrl),
                    createdAt = now,
                    updatedAt = now,
                ),
            )
        store.insert(service)
        return get(actor, service.id)
    }

    fun update(
        actor: Actor,
        serviceId: UUID,
        changes: ServiceChanges,
    ): ServiceView {
        val current = get(actor, serviceId).service
        authorization.requireOwner(actor, current.teamId)
        val changed =
            validated(
                current.copy(
                    name = changes.name?.let(ServiceRules::normalizeName) ?: current.name,
                    description = changes.description?.let(ServiceRules::normalizeDescription) ?: current.description,
                    runbookUrl =
                        if (changes.runbookUrl ==
                            null
                        ) {
                            current.runbookUrl
                        } else {
                            ServiceRules.normalizeRunbookUrl(changes.runbookUrl)
                        },
                    updatedAt = clock.instant(),
                ),
            )
        if (!store.update(changed)) throw ServiceNotFound()
        return get(actor, serviceId)
    }

    fun archive(
        actor: Actor,
        serviceId: UUID,
    ) {
        val current = get(actor, serviceId).service
        authorization.requireOwner(actor, current.teamId)
        if (!store.archive(serviceId, clock.instant())) throw ServiceNotFound()
    }

    /** Moves the service to [teamId]. Existing alerts and incidents keep their team; future alerts route to the new one. */
    fun reassign(
        actor: Actor,
        serviceId: UUID,
        teamId: UUID,
    ): ServiceView {
        authorization.requireAdmin(actor)
        if (!teamAccess.teamExists(teamId)) throw TeamNotFound(teamId)
        val current = get(actor, serviceId).service
        if (!store.update(current.copy(teamId = teamId, updatedAt = clock.instant()))) throw ServiceNotFound()
        return get(actor, serviceId)
    }

    private fun validated(service: Service): Service {
        val problem =
            ServiceRules.nameProblem(service.name)
                ?: ServiceRules.descriptionProblem(service.description)
                ?: ServiceRules.runbookUrlProblem(service.runbookUrl)
        if (problem != null) throw InvalidService(problem)
        return service
    }
}

class InvalidService(
    message: String,
) : ValidationFailed("INVALID_SERVICE", message)

class ServiceNotFound : NotFound("SERVICE_NOT_FOUND", "No active service was found")

class ServiceNameTaken : Conflict("SERVICE_NAME_TAKEN", "An active service with this name already exists")
