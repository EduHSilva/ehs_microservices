package com.silva.edu.finances.infra.config;

import io.swagger.v3.oas.annotations.OpenAPIDefinition;
import io.swagger.v3.oas.annotations.enums.SecuritySchemeType;
import io.swagger.v3.oas.annotations.info.Info;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.security.SecurityScheme;
import org.springframework.context.annotation.Configuration;

@Configuration
@OpenAPIDefinition(
        info = @Info(
                title = "Finances API",
                version = "v1",
                description = "API responsible for accounts, shares, transactions, imports, "
                        + "recurrences, cards, goals and cashflow projections. Ações sujeitas ao "
                        + "plano (contas, cartões, convites de membros, transferências e importação "
                        + "de extrato) podem responder HTTP 402 PLAN_LIMIT_EXCEEDED."
        ),
        security = @SecurityRequirement(name = "bearerAuth")
)
@SecurityScheme(
        name = "bearerAuth",
        type = SecuritySchemeType.HTTP,
        scheme = "bearer",
        bearerFormat = "JWT"
)
public class OpenApiConfig {
}
