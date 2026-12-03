package com.amina.helloAlert.identity.infrastructure

import com.amina.helloAlert.identity.application.PasswordHasher
import org.springframework.security.crypto.password.PasswordEncoder
import org.springframework.stereotype.Component

@Component
class PasswordEncoderHasher(
    private val passwordEncoder: PasswordEncoder,
) : PasswordHasher {
    override fun hash(rawPassword: String): String = requireNotNull(passwordEncoder.encode(rawPassword))
}
