package com.amina.helloAlert.identity.infrastructure

import com.amina.helloAlert.identity.application.UserDirectory
import com.amina.helloAlert.identity.application.UserDirectoryContract
import com.amina.helloAlert.support.IntegrationTest
import org.jooq.DSLContext
import org.springframework.beans.factory.annotation.Autowired
import java.sql.Timestamp
import java.time.Instant
import java.util.UUID

@IntegrationTest
class JooqUserDirectoryTest : UserDirectoryContract() {
    @Autowired
    private lateinit var dsl: DSLContext

    @Autowired
    private lateinit var userDirectory: UserDirectory

    override val directory get() = userDirectory

    override fun givenUser(
        email: String,
        fullName: String,
    ): UUID =
        UUID.randomUUID().also {
            dsl.execute(
                "INSERT INTO users (id, email, full_name, password_hash, created_at) VALUES (?, ?, ?, 'x', ?)",
                it,
                email,
                fullName,
                Timestamp.from(Instant.now()),
            )
        }

    override fun givenDeactivated(userId: UUID) {
        dsl.execute("UPDATE users SET deleted_at = ? WHERE id = ?", Timestamp.from(Instant.now()), userId)
    }
}
