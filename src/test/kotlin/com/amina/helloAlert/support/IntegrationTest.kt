package com.amina.helloAlert.support

import org.springframework.boot.test.context.SpringBootTest
import org.springframework.context.annotation.Import

/**
 * Full Spring Boot test on a random port backed by the shared PostgreSQL (pgvector) testcontainer.
 * Provides [TestFixtures]; build a [TestHttp] from `@LocalServerPort`.
 */
@Target(AnnotationTarget.CLASS)
@Retention(AnnotationRetention.RUNTIME)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(PostgresTestcontainer::class, TestFixtures::class)
annotation class IntegrationTest
