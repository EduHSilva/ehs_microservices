package com.edu.silva.budgets.infra.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import io.swagger.v3.oas.models.servers.Server;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.List;

@Configuration
public class OpenApiConfig {

    @Bean
    public OpenAPI customOpenAPI() {
        return new OpenAPI()
                .info(new Info()
                        .title("Budgets API")
                        .version("1.0.0")
                        .description("API responsible for clients, budgets, public approval links, "
                                + "kanban pipeline and payment link orchestration"))
                .servers(List.of(
                        new Server()
                                .url("/budgets")
                                .description("Gateway")
                )).components(new Components()
                        .addSecuritySchemes(
                                "bearerAuth",
                                new SecurityScheme()
                                        .type(SecurityScheme.Type.HTTP)
                                        .scheme("bearer")
                                        .bearerFormat("JWT")
                        )).addSecurityItem(
                        new SecurityRequirement()
                                .addList("bearerAuth")
                );
    }
}
