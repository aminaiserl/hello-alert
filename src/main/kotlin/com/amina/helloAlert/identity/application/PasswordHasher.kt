package com.amina.helloAlert.identity.application

/** Hashes raw passwords before they are stored. Never log or return the raw value. */
fun interface PasswordHasher {
    fun hash(rawPassword: String): String
}
