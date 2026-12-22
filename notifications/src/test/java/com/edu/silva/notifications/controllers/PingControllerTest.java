package com.edu.silva.notifications.controllers;

import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.client.RestTestClient;

import static org.assertj.core.api.Assertions.assertThat;

class PingControllerTest {

    @Test
    void shouldReturnServiceStatus() {
        assertThat(new PingController().index()).isEqualTo("Email service on");
    }

    @Test
    void shouldExposeRootEndpoint() {
        RestTestClient client = RestTestClient.bindToController(new PingController()).build();

        client.get()
                .uri("/")
                .exchange()
                .expectStatus().isOk()
                .expectBody(String.class)
                .isEqualTo("Email service on");
    }
}
