package com.edu.silva.tasks.infra.exceptions;

import com.edu.silva.common.DefaultResponse;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.mock.http.MockHttpInputMessage;

import static org.assertj.core.api.Assertions.assertThat;

class GlobalExceptionsHandlerTest {

    private final GlobalExceptionsHandler handler = new GlobalExceptionsHandler();

    @Test
    void shouldMapEntityNotFoundTo404() {
        ResponseEntity<DefaultResponse<Void>> response = handler.handleEntityNotFound(
                new CustomExceptions.EntityNotFoundException("Task", "123"));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().getMessage()).isEqualTo("Task não encontrado: 123");
    }

    @Test
    void shouldMapInvalidTaskCompletionTo400() {
        ResponseEntity<DefaultResponse<Void>> response = handler.handleInvalidTaskCompletion(
                new CustomExceptions.InvalidTaskCompletionException("invalid completion"));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().getMessage()).isEqualTo("invalid completion");
    }

    @Test
    void shouldMapUnreadableMessageToBadRequest() {
        HttpMessageNotReadableException exception = new HttpMessageNotReadableException(
                "bad json", new MockHttpInputMessage(new byte[0]));

        ResponseEntity<DefaultResponse<Void>> response = handler.handleBadRequest(exception);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().getMessage()).isEqualTo("Invalid request");
    }

    @Test
    void shouldMapUnexpectedRuntimeExceptionTo500() {
        ResponseEntity<DefaultResponse<Void>> response = handler.handleGeneric(new IllegalStateException("boom"));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.INTERNAL_SERVER_ERROR);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().getMessage()).isEqualTo("Internal server error");
    }
}
