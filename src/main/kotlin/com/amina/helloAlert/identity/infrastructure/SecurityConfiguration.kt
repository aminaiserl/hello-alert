package com.amina.helloAlert.identity.infrastructure

import com.amina.helloAlert.identity.application.CurrentActor
import com.amina.helloAlert.identity.application.TeamAccess
import com.amina.helloAlert.identity.application.TeamAuthorization
import com.amina.helloAlert.shared.api.ApiError
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.security.config.annotation.web.builders.HttpSecurity
import org.springframework.security.config.http.SessionCreationPolicy
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder
import org.springframework.security.crypto.password.PasswordEncoder
import org.springframework.security.web.AuthenticationEntryPoint
import org.springframework.security.web.SecurityFilterChain
import org.springframework.security.web.access.AccessDeniedHandler
import tools.jackson.databind.json.JsonMapper

/**
 * MVP authentication: stateless HTTP Basic against database users (email + password).
 * 401/403 responses are JSON [ApiError]s and deliberately omit `WWW-Authenticate` so browsers
 * do not show their native login dialog; the React app renders its own sign-in form.
 * Fine-grained, team-scoped authorization happens in application use cases via [TeamAuthorization].
 */
@Configuration
class SecurityConfiguration {
    @Bean
    fun passwordEncoder(): PasswordEncoder = BCryptPasswordEncoder()

    @Bean
    fun teamAuthorization(teamAccess: TeamAccess): TeamAuthorization = TeamAuthorization(teamAccess)

    @Bean
    fun currentActor(): CurrentActor = SecurityContextCurrentActor()

    @Bean
    fun securityFilterChain(
        http: HttpSecurity,
        jsonMapper: JsonMapper,
    ): SecurityFilterChain {
        val entryPoint =
            AuthenticationEntryPoint { _, response, _ ->
                response.status = HttpStatus.UNAUTHORIZED.value()
                response.contentType = MediaType.APPLICATION_JSON_VALUE
                jsonMapper.writeValue(
                    response.outputStream,
                    ApiError("UNAUTHENTICATED", "Authentication required", ApiError.currentCorrelationId()),
                )
            }
        val deniedHandler =
            AccessDeniedHandler { _, response, _ ->
                response.status = HttpStatus.FORBIDDEN.value()
                response.contentType = MediaType.APPLICATION_JSON_VALUE
                jsonMapper.writeValue(
                    response.outputStream,
                    ApiError("FORBIDDEN", "Access denied", ApiError.currentCorrelationId()),
                )
            }
        http.csrf { it.disable() }
        http.sessionManagement { it.sessionCreationPolicy(SessionCreationPolicy.STATELESS) }
        http.authorizeHttpRequests {
            it.requestMatchers("/v3/api-docs/**", "/swagger-ui/**", "/swagger-ui.html", "/actuator/health/**").permitAll()
            it.requestMatchers("/api/**").authenticated()
            it.anyRequest().permitAll()
        }
        http.httpBasic { it.authenticationEntryPoint(entryPoint) }
        http.exceptionHandling {
            it.authenticationEntryPoint(entryPoint)
            it.accessDeniedHandler(deniedHandler)
        }
        return http.build()
    }
}
