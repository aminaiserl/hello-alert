package com.amina.helloAlert.support

import org.springframework.boot.test.context.SpringBootTest
import org.springframework.context.annotation.Import

/**
 * Full Spring Boot test on a random port backed by the shared PostgreSQL (pgvector) testcontainer.
 * Provides [TestFixtures]; build a [TestHttp] from `@LocalServerPort`. The alert escalation poller and the postmortem regeneration worker are off.
 */
@Target(AnnotationTarget.CLASS)
@Retention(AnnotationRetention.RUNTIME)
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    // Escalation and postmortem regeneration are driven explicitly in tests, never by background workers.
    properties = [
        "helloalert.alerts.escalation.poller-enabled=false",
        "helloalert.postmortem.regeneration.worker-enabled=false",
    ],
)
@Import(PostgresTestcontainer::class, TestFixtures::class)
annotation class IntegrationTest
