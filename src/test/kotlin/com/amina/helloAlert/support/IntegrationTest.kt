package com.amina.helloAlert.support

import org.springframework.boot.test.context.SpringBootTest
import org.springframework.context.annotation.Import

/**
 * Full Spring Boot test on a random port backed by the shared PostgreSQL (pgvector) testcontainer.
 * Provides [TestFixtures]; build a [TestHttp] from `@LocalServerPort`. The alert escalation poller is off.
 */
@Target(AnnotationTarget.CLASS)
@Retention(AnnotationRetention.RUNTIME)
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    // Escalation is driven explicitly in tests (with their own clock), never by the background poller.
    properties = ["helloalert.alerts.escalation.poller-enabled=false"],
)
@Import(PostgresTestcontainer::class, TestFixtures::class)
annotation class IntegrationTest
