package com.silva.edu.finances.controllers;

import com.silva.edu.finances.domain.dtos.request.UpdateUserPreferenceRequestDTO;
import com.silva.edu.finances.domain.dtos.response.UserPreferenceResponseDTO;
import com.silva.edu.finances.infra.exceptions.GlobalExceptionsHandler;
import com.silva.edu.finances.services.UserPreferenceService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.client.RestTestClient;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class UserPreferenceControllerTest {

    @Mock
    private UserPreferenceService service;

    private RestTestClient client;

    @BeforeEach
    void setUp() {
        client = RestTestClient.bindToController(new UserPreferenceController(service))
                .configureServer(builder -> builder.setControllerAdvice(new GlobalExceptionsHandler()))
                .build();
    }

    @Test
    void returnsCurrentPreferences() {
        when(service.getCurrent()).thenReturn(new UserPreferenceResponseDTO(true, "BRL"));

        client.get().uri("/preferences")
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.message").isEqualTo("Preferences found successfully")
                .jsonPath("$.data.showBusinessAccount").isEqualTo(true)
                .jsonPath("$.data.currency").isEqualTo("BRL");
    }

    @Test
    void updatesCurrentPreferences() {
        when(service.updateCurrent(any(UpdateUserPreferenceRequestDTO.class)))
                .thenReturn(new UserPreferenceResponseDTO(false, "BRL"));

        client.put().uri("/preferences")
                .contentType(MediaType.APPLICATION_JSON)
                .body("""
                        {"showBusinessAccount":false,"currency":"BRL"}
                        """)
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.message").isEqualTo("Preferences updated successfully")
                .jsonPath("$.data.showBusinessAccount").isEqualTo(false)
                .jsonPath("$.data.currency").isEqualTo("BRL");

        ArgumentCaptor<UpdateUserPreferenceRequestDTO> captor =
                ArgumentCaptor.forClass(UpdateUserPreferenceRequestDTO.class);
        verify(service).updateCurrent(captor.capture());
        assertThat(captor.getValue().showBusinessAccount()).isFalse();
        assertThat(captor.getValue().currency()).isEqualTo("BRL");
    }

    @Test
    void rejectsUnsupportedCurrency() {
        client.put().uri("/preferences")
                .contentType(MediaType.APPLICATION_JSON)
                .body("""
                        {"showBusinessAccount":true,"currency":"USD"}
                        """)
                .exchange()
                .expectStatus().isBadRequest()
                .expectBody()
                .jsonPath("$.message").isEqualTo("Invalid request");

        verify(service, never()).updateCurrent(any());
    }

    @Test
    void rejectsMissingShowBusinessAccount() {
        client.put().uri("/preferences")
                .contentType(MediaType.APPLICATION_JSON)
                .body("""
                        {"currency":"BRL"}
                        """)
                .exchange()
                .expectStatus().isBadRequest();

        verify(service, never()).updateCurrent(any());
    }
}
