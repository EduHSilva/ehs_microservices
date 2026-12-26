package com.edu.silva.study.infra.config

import com.edu.silva.common.BuildInfo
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
    companion object {
        private const val DESCRIPTION = "API responsible for notes, projects, focus sessions, SRS flashcards, " +
            "ABNT review, exam simulations, monthly free quotas and prepaid study credits"
    }

    @Bean
    fun customOpenAPI(): OpenAPI? {
        return OpenAPI()
            .info(
                Info()
                    .title("Study API")
                    .version(BuildInfo.versionLabel("1.0.0"))
                    .description(BuildInfo.describe(DESCRIPTION))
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
