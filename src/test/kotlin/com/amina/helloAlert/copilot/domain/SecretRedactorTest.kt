package com.amina.helloAlert.copilot.domain

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Test

class SecretRedactorTest {
    @Test
    fun `masks credentials, tokens and keys but keeps ordinary incident text`() {
        val text =
            """
            Checkout returns 502 since 10:02 on pod api-7f9c in namespace payments.
            password=hunter2 and api_key: "sk-live-abcdef1234567890abcdef"
            Authorization: Bearer eyJhbGciOiJIUzI1NiJ9.eyJzdWIiOiIxIn0.c2lnbmF0dXJl
            AWS AKIAIOSFODNN7EXAMPLE and https://user:s3cret@db.internal:5432/app
            -----BEGIN RSA PRIVATE KEY-----
            MIIEowIBAAKCAQEA
            -----END RSA PRIVATE KEY-----
            """.trimIndent()

        val redacted = SecretRedactor.redact(text)

        listOf("hunter2", "sk-live-abcdef1234567890abcdef", "eyJhbGciOiJIUzI1NiJ9", "AKIAIOSFODNN7EXAMPLE", "s3cret", "MIIEowIBAAKCAQEA")
            .forEach { assertFalse(redacted.contains(it), "$it leaked: $redacted") }
        assertEquals(
            "Checkout returns 502 since 10:02 on pod api-7f9c in namespace payments.",
            redacted.lines().first(),
        )
        assertEquals("password=[REDACTED] and api_key: \"[REDACTED]\"", redacted.lines()[1])
    }

    @Test
    fun `leaves text without secrets unchanged`() {
        val text = "Error rate 12% on checkout-api; deploy 2026.12.04-3 rolled out at 09:58."

        assertEquals(text, SecretRedactor.redact(text))
    }
}
