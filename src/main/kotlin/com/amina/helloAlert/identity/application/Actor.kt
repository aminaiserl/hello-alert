package com.amina.helloAlert.identity.application

import java.util.UUID

/** The authenticated user performing a use case. Pass it into application services explicitly. */
data class Actor(
    val userId: UUID,
    val email: String,
    val fullName: String,
    val isAdmin: Boolean,
)

/** Driving adapters (controllers) obtain the current [Actor] through this port. */
fun interface CurrentActor {
    fun get(): Actor
}
