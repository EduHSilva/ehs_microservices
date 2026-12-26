package com.edu.silva.users.infra.config;

import com.edu.silva.common.BuildInfo;
import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityScheme;
import io.swagger.v3.oas.models.servers.Server;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.List;

@Configuration
public class OpenApiConfig {

    private static final String DESCRIPTION = "API responsible for authentication, users, roles, companies, "
            + "employees/helpers/third parties and internal profiles";

    @Bean
    public OpenAPI customOpenAPI() {
        return new OpenAPI()
                .info(new Info()
                        .title("Users API")
                        .version(BuildInfo.versionLabel("1.0.0"))
                        .description(BuildInfo.describe(DESCRIPTION)))
                .servers(List.of(
                        new Server()
                                .url("/users")
                                .description("Gateway")
                )).components(new Components()
                        .addSecuritySchemes(
                                "bearerAuth",
                                new SecurityScheme()
                                        .type(SecurityScheme.Type.HTTP)
                                        .scheme("bearer")
                                        .bearerFormat("JWT")
                        ));
    }
}
