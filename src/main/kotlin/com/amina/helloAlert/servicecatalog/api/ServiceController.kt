package com.amina.helloAlert.servicecatalog.api

import com.amina.helloAlert.identity.application.CurrentActor
import com.amina.helloAlert.servicecatalog.application.ServiceCatalog
import com.amina.helloAlert.servicecatalog.application.ServiceChanges
import com.amina.helloAlert.servicecatalog.application.ServiceDraft
import com.amina.helloAlert.servicecatalog.application.ServiceView
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.security.SecurityRequirement
import io.swagger.v3.oas.annotations.tags.Tag
import org.springframework.http.HttpStatus
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PatchMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController
import java.time.Instant
import java.util.UUID

@RestController
@Tag(name = "servicecatalog")
class ServiceController(
    private val currentActor: CurrentActor,
    private val catalog: ServiceCatalog,
) {
    @GetMapping("/api/v1/services")
    @Operation(summary = "List active services (every authenticated user)", security = [SecurityRequirement(name = "basicAuth")])
    fun list(
        @RequestParam(required = false) teamId: UUID?,
        @RequestParam(required = false) query: String?,
    ): List<ServiceResponse> = catalog.list(currentActor.get(), teamId, query).map(ServiceResponse::from)

    @GetMapping("/api/v1/services/{serviceId}")
    @Operation(summary = "Get an active service", security = [SecurityRequirement(name = "basicAuth")])
    fun get(
        @PathVariable serviceId: UUID,
    ): ServiceResponse = ServiceResponse.from(catalog.get(currentActor.get(), serviceId))

    @PostMapping("/api/v1/teams/{teamId}/services")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Create a service for a team (team owner or administrator)", security = [SecurityRequirement(name = "basicAuth")])
    fun create(
        @PathVariable teamId: UUID,
        @RequestBody request: CreateServiceRequest,
    ): ServiceResponse =
        ServiceResponse.from(
            catalog.create(currentActor.get(), teamId, ServiceDraft(request.name, request.description, request.runbookUrl)),
        )

    @PatchMapping("/api/v1/services/{serviceId}")
    @Operation(summary = "Edit a service (team owner or administrator)", security = [SecurityRequirement(name = "basicAuth")])
    fun update(
        @PathVariable serviceId: UUID,
        @RequestBody request: UpdateServiceRequest,
    ): ServiceResponse =
        ServiceResponse.from(
            catalog.update(currentActor.get(), serviceId, ServiceChanges(request.name, request.description, request.runbookUrl)),
        )

    @PostMapping("/api/v1/services/{serviceId}/archive")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Archive a service (team owner or administrator)", security = [SecurityRequirement(name = "basicAuth")])
    fun archive(
        @PathVariable serviceId: UUID,
    ) = catalog.archive(currentActor.get(), serviceId)

    @PostMapping("/api/v1/services/{serviceId}/reassign")
    @Operation(summary = "Reassign a service to another team (administrator)", security = [SecurityRequirement(name = "basicAuth")])
    fun reassign(
        @PathVariable serviceId: UUID,
        @RequestBody request: ReassignServiceRequest,
    ): ServiceResponse = ServiceResponse.from(catalog.reassign(currentActor.get(), serviceId, request.teamId))
}

data class CreateServiceRequest(
    val name: String,
    val description: String? = null,
    val runbookUrl: String? = null,
)

data class UpdateServiceRequest(
    val name: String? = null,
    val description: String? = null,
    val runbookUrl: String? = null,
)

data class ReassignServiceRequest(
    val teamId: UUID,
)

data class ServiceResponse(
    val id: UUID,
    val name: String,
    val description: String,
    val teamId: UUID,
    val teamName: String,
    val runbookUrl: String?,
    val createdAt: Instant,
    val updatedAt: Instant,
) {
    companion object {
        fun from(view: ServiceView) =
            with(view.service) { ServiceResponse(id, name, description, teamId, view.teamName, runbookUrl, createdAt, updatedAt) }
    }
}
