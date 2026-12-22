package com.edu.silva.budgets.infra.exceptions;

import com.edu.silva.common.DefaultResponse;
import org.junit.jupiter.api.Test;
import org.springframework.core.MethodParameter;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.BeanPropertyBindingResult;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class GlobalExceptionsHandlerTest {

    private final GlobalExceptionsHandler handler = new GlobalExceptionsHandler();

    @SuppressWarnings("unused")
    private static void dummyEndpoint(String value) {
    }

    @Test
    void shouldHandleInvalidStatusAsBadRequest() {
        ResponseEntity<DefaultResponse<Void>> response =
                handler.handleInvalidStatus(new CustomExceptions.InvalidStatusException("Transição inválida"));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().getMessage()).isEqualTo("Transição inválida");
    }

    @Test
    void shouldHandleEntityNotFoundAsNotFound() {
        UUID id = UUID.randomUUID();

        ResponseEntity<DefaultResponse<Void>> response =
                handler.handleEntityNotFound(new CustomExceptions.EntityNotFoundException("Client", id));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().getMessage()).isEqualTo("Client não encontrado: " + id);
    }

    @Test
    void shouldHandleUnreadableBodyAsBadRequest() {
        HttpMessageNotReadableException exception = new HttpMessageNotReadableException(
                "Corpo inválido", new IllegalArgumentException("json malformado"), null);

        ResponseEntity<DefaultResponse<Void>> response =
                handler.handleUnreadableBody(exception);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().getMessage())
                .isEqualTo("Corpo da requisição inválido: json malformado");
    }

    @Test
    void shouldHandleInvalidBodyWithJoinedFieldErrors() throws Exception {
        BeanPropertyBindingResult bindingResult = new BeanPropertyBindingResult(new Object(), "request");
        bindingResult.addError(new FieldError("request", "name", "must not be blank"));
        bindingResult.addError(new FieldError("request", "email", "must be a well-formed email address"));
        MethodParameter parameter = new MethodParameter(
                GlobalExceptionsHandlerTest.class.getDeclaredMethod("dummyEndpoint", String.class), 0);
        MethodArgumentNotValidException exception =
                new MethodArgumentNotValidException(parameter, bindingResult);

        ResponseEntity<DefaultResponse<Void>> response =
                handler.handleInvalidBody(exception);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().getMessage())
                .contains("name: must not be blank")
                .contains("email: must be a well-formed email address");
    }

    @Test
    void shouldHandleGenericRuntimeExceptionAsInternalServerError() {
        ResponseEntity<DefaultResponse<Void>> response =
                handler.handleGeneric(new RuntimeException("falha inesperada"));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.INTERNAL_SERVER_ERROR);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().getMessage()).isEqualTo("falha inesperada");
    }
}
