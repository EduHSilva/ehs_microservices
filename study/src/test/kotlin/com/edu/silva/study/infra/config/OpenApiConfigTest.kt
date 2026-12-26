package com.edu.silva.study.infra.config

import io.swagger.v3.oas.models.security.SecurityScheme
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

class OpenApiConfigTest {

    @Test
    fun `custom open api defines study information server and bearer security scheme`() {
        val openApi = OpenApiConfig().customOpenAPI()

        assertThat(openApi).isNotNull()
        assertThat(openApi!!.info.title).isEqualTo("Study API")
        assertThat(openApi.info.version).isEqualTo("1.0.0")
        assertThat(openApi.info.description)
            .isEqualTo(
                "API responsible for notes, projects, focus sessions, SRS flashcards, " +
                    "ABNT review, exam simulations, monthly free quotas and prepaid study credits"
            )

        assertThat(openApi.servers).hasSize(1)
        assertThat(openApi.servers[0].url).isEqualTo("/study")
        assertThat(openApi.servers[0].description).isEqualTo("Gateway")

        assertThat(openApi.components).isNotNull()
        val scheme = openApi.components.securitySchemes["bearerAuth"]
        assertThat(scheme).isNotNull()
        assertThat(scheme!!.type).isEqualTo(SecurityScheme.Type.HTTP)
        assertThat(scheme.scheme).isEqualTo("bearer")
        assertThat(scheme.bearerFormat).isEqualTo("JWT")
    }
}
