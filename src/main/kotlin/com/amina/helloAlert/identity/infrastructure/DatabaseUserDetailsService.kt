package com.amina.helloAlert.identity.infrastructure

import com.amina.helloAlert.identity.application.Actor
import com.amina.helloAlert.identity.application.CurrentActor
import org.jooq.DSLContext
import org.springframework.security.core.authority.SimpleGrantedAuthority
import org.springframework.security.core.context.SecurityContextHolder
import org.springframework.security.core.userdetails.User
import org.springframework.security.core.userdetails.UserDetails
import org.springframework.security.core.userdetails.UserDetailsService
import org.springframework.security.core.userdetails.UsernameNotFoundException
import org.springframework.stereotype.Service
import java.util.Locale
import java.util.UUID

/** Spring Security principal carrying the application user's identity. */
class HelloAlertUserDetails(
    val actor: Actor,
    passwordHash: String,
) : User(
        actor.email,
        passwordHash,
        buildList {
            add(SimpleGrantedAuthority("ROLE_USER"))
            if (actor.isAdmin) add(SimpleGrantedAuthority("ROLE_ADMIN"))
        },
    )

@Service
class DatabaseUserDetailsService(
    private val dsl: DSLContext,
) : UserDetailsService {
    override fun loadUserByUsername(username: String): UserDetails {
        val record =
            dsl
                .fetchOptional(
                    "SELECT id, email, full_name, is_admin, password_hash FROM users WHERE LOWER(email) = ? AND deleted_at IS NULL",
                    username.trim().lowercase(Locale.ROOT),
                ).orElseThrow { UsernameNotFoundException("Unknown user") }
        val actor =
            Actor(
                userId = record.get(0, UUID::class.java),
                email = record.get(1, String::class.java),
                fullName = record.get(2, String::class.java),
                isAdmin = record.get(3, Boolean::class.java),
            )
        return HelloAlertUserDetails(actor, record.get(4, String::class.java))
    }
}

class SecurityContextCurrentActor : CurrentActor {
    override fun get(): Actor {
        val principal = SecurityContextHolder.getContext().authentication?.principal
        return (principal as? HelloAlertUserDetails)?.actor
            ?: throw IllegalStateException("No authenticated helloAlert user in the security context")
    }
}
