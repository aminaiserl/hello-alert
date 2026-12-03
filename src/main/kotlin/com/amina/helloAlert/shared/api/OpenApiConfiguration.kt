package com.amina.helloAlert.shared.api

import io.swagger.v3.oas.models.Components
import io.swagger.v3.oas.models.OpenAPI
import io.swagger.v3.oas.models.info.Info
import io.swagger.v3.oas.models.security.SecurityScheme
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration

@Configuration
class OpenApiConfiguration {
    @Bean
    fun helloAlertOpenApi(): OpenAPI =
        OpenAPI()
            .info(Info().title("helloAlert API").version("1.0.0"))
            .components(
                Components().addSecuritySchemes(
                    "basicAuth",
                    SecurityScheme().type(SecurityScheme.Type.HTTP).scheme("basic"),
                ),
            )
}
