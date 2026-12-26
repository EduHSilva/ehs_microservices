package com.silva.edu.finances.infra.config;

import com.edu.silva.common.BuildInfo;
import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class OpenApiConfig {

    private static final String DESCRIPTION = "API responsible for accounts, shares, transactions, imports, "
            + "recurrences, cards, goals and cashflow projections. Ações sujeitas ao "
            + "plano (contas, cartões, convites de membros, transferências e importação "
            + "de extrato) podem responder HTTP 402 PLAN_LIMIT_EXCEEDED.";

    @Bean
    public OpenAPI customOpenAPI() {
        return new OpenAPI()
                .info(new Info()
                        .title("Finances API")
                        .version(BuildInfo.versionLabel("v1"))
                        .description(BuildInfo.describe(DESCRIPTION)))
                .components(new Components()
                        .addSecuritySchemes(
                                "bearerAuth",
                                new SecurityScheme()
                                        .type(SecurityScheme.Type.HTTP)
                                        .scheme("bearer")
                                        .bearerFormat("JWT")
                        ))
                .addSecurityItem(new SecurityRequirement().addList("bearerAuth"));
    }
}
