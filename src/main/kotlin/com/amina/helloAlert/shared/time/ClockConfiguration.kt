package com.amina.helloAlert.shared.time

import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import java.time.Clock

/** Inject [Clock] instead of calling `Instant.now()` so time-based rules stay testable. */
@Configuration
class ClockConfiguration {
    @Bean
    fun clock(): Clock = Clock.systemUTC()
}
