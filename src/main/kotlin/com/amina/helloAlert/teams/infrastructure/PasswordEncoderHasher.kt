package com.amina.helloAlert.teams.infrastructure

import com.amina.helloAlert.teams.application.PasswordHasher
import org.springframework.security.crypto.password.PasswordEncoder
import org.springframework.stereotype.Component

@Component
class PasswordEncoderHasher(
    private val passwordEncoder: PasswordEncoder,
) : PasswordHasher {
    override fun hash(rawPassword: String): String = requireNotNull(passwordEncoder.encode(rawPassword))
}
