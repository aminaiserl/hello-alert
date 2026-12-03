package com.amina.helloAlert.identity.infrastructure

import org.jooq.DSLContext
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Value
import org.springframework.boot.ApplicationArguments
import org.springframework.boot.ApplicationRunner
import org.springframework.security.crypto.password.PasswordEncoder
import org.springframework.stereotype.Component
import java.sql.Timestamp
import java.time.Clock
import java.util.Locale
import java.util.UUID

/**
 * Creates the instance administrator on first start if none exists.
 * Credentials come from `helloalert.admin.username` / `helloalert.admin.password` (default admin/admin, MVP only).
 */
@Component
class AdministratorBootstrap(
    private val dsl: DSLContext,
    private val passwordEncoder: PasswordEncoder,
    private val clock: Clock,
    @Value("\${helloalert.admin.username:admin}") private val username: String,
    @Value("\${helloalert.admin.password:admin}") private val password: String,
) : ApplicationRunner {
    private val log = LoggerFactory.getLogger(javaClass)

    override fun run(args: ApplicationArguments) {
        dsl.transaction { configuration ->
            val tx =
                org.jooq.impl.DSL
                    .using(configuration)
            tx.execute("LOCK TABLE users IN SHARE ROW EXCLUSIVE MODE")
            if (tx.fetchExists(tx.selectOne().from("users").where("is_admin AND deleted_at IS NULL"))) return@transaction
            tx.execute(
                "INSERT INTO users (id, email, full_name, password_hash, is_admin, created_at) VALUES (?, ?, ?, ?, TRUE, ?)",
                UUID.randomUUID(),
                username.trim().lowercase(Locale.ROOT),
                "Instance Administrator",
                passwordEncoder.encode(password),
                Timestamp.from(clock.instant()),
            )
            log.info("Created instance administrator account '{}'", username)
        }
    }
}
