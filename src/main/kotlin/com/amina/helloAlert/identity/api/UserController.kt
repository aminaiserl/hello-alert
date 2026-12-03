package com.amina.helloAlert.identity.api

import com.amina.helloAlert.identity.application.CreateUserCommand
import com.amina.helloAlert.identity.application.CurrentActor
import com.amina.helloAlert.identity.application.UserAccount
import com.amina.helloAlert.identity.application.UserManagement
import com.amina.helloAlert.identity.application.UserPage
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.security.SecurityRequirement
import org.springframework.http.HttpStatus
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController
import java.time.Instant
import java.util.UUID

@RestController
@RequestMapping("/api/v1/users")
class UserController(
    private val currentActor: CurrentActor,
    private val userManagement: UserManagement,
) {
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Create a user (administrator)", security = [SecurityRequirement(name = "basicAuth")])
    fun create(
        @RequestBody request: CreateUserRequest,
    ): UserResponse =
        UserResponse.from(
            userManagement.create(currentActor.get(), CreateUserCommand(request.email, request.fullName, request.initialPassword)),
        )

    @GetMapping
    @Operation(summary = "Search active users (administrator)", security = [SecurityRequirement(name = "basicAuth")])
    fun list(
        @RequestParam(required = false) query: String?,
        @RequestParam(defaultValue = "0") page: Int,
        @RequestParam(defaultValue = "20") size: Int,
    ): UserPageResponse = UserPageResponse.from(userManagement.list(currentActor.get(), query, page, size))

    @PutMapping("/{userId}/password")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Reset a user's password (administrator)", security = [SecurityRequirement(name = "basicAuth")])
    fun resetPassword(
        @PathVariable userId: UUID,
        @RequestBody request: ResetPasswordRequest,
    ) = userManagement.resetPassword(currentActor.get(), userId, request.password)

    @DeleteMapping("/{userId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(
        summary = "Deactivate a user and end their memberships (administrator)",
        security = [SecurityRequirement(name = "basicAuth")],
    )
    fun deactivate(
        @PathVariable userId: UUID,
    ) = userManagement.deactivate(currentActor.get(), userId)
}

data class CreateUserRequest(
    val email: String,
    val fullName: String,
    val initialPassword: String,
) {
    override fun toString() = "CreateUserRequest(email=$email, fullName=$fullName)"
}

data class ResetPasswordRequest(
    val password: String,
) {
    override fun toString() = "ResetPasswordRequest(***)"
}

data class UserResponse(
    val id: UUID,
    val email: String,
    val fullName: String,
    val isAdmin: Boolean,
    val createdAt: Instant,
) {
    companion object {
        fun from(account: UserAccount) = UserResponse(account.id, account.email, account.fullName, account.isAdmin, account.createdAt)
    }
}

data class UserPageResponse(
    val items: List<UserResponse>,
    val page: Int,
    val size: Int,
    val total: Long,
) {
    companion object {
        fun from(page: UserPage) = UserPageResponse(page.items.map(UserResponse::from), page.page, page.size, page.total)
    }
}
