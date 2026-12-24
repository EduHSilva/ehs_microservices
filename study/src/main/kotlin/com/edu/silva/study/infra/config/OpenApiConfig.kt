package com.edu.silva.study.infra.config

import io.swagger.v3.oas.models.Components
import io.swagger.v3.oas.models.OpenAPI
import io.swagger.v3.oas.models.info.Info
import io.swagger.v3.oas.models.security.SecurityRequirement
import io.swagger.v3.oas.models.security.SecurityScheme
import io.swagger.v3.oas.models.servers.Server
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration

@Configuration
class OpenApiConfig {
    @Bean
    fun customOpenAPI(): OpenAPI? {
        return OpenAPI()
            .info(
                Info()
                    .title("Study API")
                    .version("1.0.0")
                    .description("API responsible for notes, projects, focus sessions, SRS flashcards, "
                        + "ABNT review and exam simulations")
            )
            .servers(
                listOf<Server?>(
                    Server()
                        .url("/study")
                        .description("Gateway")
                )
            ).components(
                Components()
                    .addSecuritySchemes(
                        "bearerAuth",
                        SecurityScheme()
                            .type(SecurityScheme.Type.HTTP)
                            .scheme("bearer")
                            .bearerFormat("JWT")
                    )
            ).addSecurityItem(
                SecurityRequirement().addList("bearerAuth")
            )
    }
}