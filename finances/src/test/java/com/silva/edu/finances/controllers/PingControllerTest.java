package com.silva.edu.finances.controllers;

import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.client.RestTestClient;

class PingControllerTest {

    @Test
    void returnsPong() {
        RestTestClient client = RestTestClient.bindToController(new PingController()).build();

        client.get().uri("/ping")
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.message").isEqualTo("pong");
    }
}
