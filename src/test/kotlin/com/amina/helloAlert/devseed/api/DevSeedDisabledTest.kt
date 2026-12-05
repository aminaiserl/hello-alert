package com.amina.helloAlert.devseed.api

import com.amina.helloAlert.support.Credentials
import com.amina.helloAlert.support.IntegrationTest
import com.amina.helloAlert.support.TestHttp
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.springframework.boot.test.web.server.LocalServerPort

/** Without the `dev` profile the seed endpoint does not exist. */
@IntegrationTest
class DevSeedDisabledTest {
    @LocalServerPort
    private var port: Int = 0

    @Test
    fun `the seed endpoint is not found outside the dev profile`() {
        val response = TestHttp(port).post("/api/v1/dev/seed", null, Credentials.ADMIN)

        assertEquals(404, response.statusCode(), response.body())
    }
}
