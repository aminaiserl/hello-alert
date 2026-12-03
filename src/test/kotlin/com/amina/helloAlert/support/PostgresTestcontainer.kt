package com.amina.helloAlert.support

import org.springframework.boot.test.context.TestConfiguration
import org.springframework.boot.testcontainers.service.connection.ServiceConnection
import org.springframework.context.annotation.Bean
import org.testcontainers.postgresql.PostgreSQLContainer
import org.testcontainers.utility.DockerImageName

/**
 * Shared PostgreSQL (with pgvector) for Spring integration tests.
 * Import with `@Import(PostgresTestcontainer::class)` or use [IntegrationTest].
 * The container is a singleton reused across Spring contexts in one JVM.
 */
@TestConfiguration(proxyBeanMethods = false)
class PostgresTestcontainer {
    @Bean
    @ServiceConnection
    fun postgres(): PostgreSQLContainer = CONTAINER

    companion object {
        val CONTAINER: PostgreSQLContainer by lazy {
            PostgreSQLContainer(
                DockerImageName.parse("pgvector/pgvector:pg17").asCompatibleSubstituteFor("postgres"),
            ).apply { start() }
        }
    }
}
