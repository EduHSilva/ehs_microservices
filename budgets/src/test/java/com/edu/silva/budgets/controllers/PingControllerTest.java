package com.edu.silva.budgets.controllers;

import com.edu.silva.common.DefaultResponse;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.client.RestTestClient;

import static org.assertj.core.api.Assertions.assertThat;

class PingControllerTest {

    @Test
    void shouldReturnPongMessage() {
        DefaultResponse<Void> response = new PingController().index();

        assertThat(response.getMessage()).isEqualTo("pong");
        assertThat(response.getData()).isNull();
    }

    @Test
    void shouldExposePingEndpoint() {
        RestTestClient client = RestTestClient.bindToController(new PingController()).build();

        client.get()
                .uri("/ping")
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.message").isEqualTo("pong");
    }
}
