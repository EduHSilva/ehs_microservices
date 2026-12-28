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
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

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

    @Test
    void shouldHandleTypeMismatchAsBadRequest() {
        ResponseEntity<DefaultResponse<Void>> response =
                handler.handleTypeMismatch(new MethodArgumentTypeMismatchException("abc", UUID.class, "token", null, null));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().getMessage()).isEqualTo("Requisição inválida");
    }

    @Test
    void shouldHandleBadRequestAsBadRequest() {
        ResponseEntity<DefaultResponse<Void>> response =
                handler.handleBadRequest(new CustomExceptions.BadRequestException("total zero"));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().getMessage()).isEqualTo("total zero");
    }

    @Test
    void shouldHandleConflictAsConflict() {
        ResponseEntity<DefaultResponse<Void>> response =
                handler.handleConflict(new CustomExceptions.ConflictException("orçamento já pago"));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().getMessage()).isEqualTo("orçamento já pago");
    }

    @Test
    void shouldHandleGoneAsGone() {
        ResponseEntity<DefaultResponse<Void>> response =
                handler.handleGone(new CustomExceptions.GoneException("Link público expirado"));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.GONE);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().getMessage()).isEqualTo("Link público expirado");
    }

    @Test
    void shouldHandlePaymentIntegrationStatus() {
        ResponseEntity<DefaultResponse<Void>> serviceUnavailable =
                handler.handlePaymentIntegration(
                        new CustomExceptions.PaymentIntegrationException(503, "indisponível"));
        ResponseEntity<DefaultResponse<Void>> badGateway =
                handler.handlePaymentIntegration(
                        new CustomExceptions.PaymentIntegrationException(502, "falha"));
        ResponseEntity<DefaultResponse<Void>> fallback =
                handler.handlePaymentIntegration(
                        new CustomExceptions.PaymentIntegrationException(200, "status inválido"));

        assertThat(serviceUnavailable.getStatusCode()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
        assertThat(badGateway.getStatusCode()).isEqualTo(HttpStatus.BAD_GATEWAY);
        assertThat(fallback.getStatusCode()).isEqualTo(HttpStatus.BAD_GATEWAY);
        assertThat(serviceUnavailable.getBody()).isNotNull();
        assertThat(serviceUnavailable.getBody().getMessage()).isEqualTo("indisponível");
    }

    @Test
    void shouldHandleFinanceIntegrationStatus() {
        ResponseEntity<DefaultResponse<Void>> unavailable =
                handler.handleFinanceIntegration(
                        new CustomExceptions.FinanceIntegrationException(503, "indisponível"));
        ResponseEntity<DefaultResponse<Void>> fallback =
                handler.handleFinanceIntegration(
                        new CustomExceptions.FinanceIntegrationException(200, "status inválido"));

        assertThat(unavailable.getStatusCode()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
        assertThat(fallback.getStatusCode()).isEqualTo(HttpStatus.BAD_GATEWAY);
        assertThat(unavailable.getBody()).isNotNull();
        assertThat(unavailable.getBody().getMessage()).isEqualTo("indisponível");
    }

    @Test
    void shouldHandlePlanLimitExceededAsPaymentRequired() {
        ResponseEntity<com.edu.silva.budgets.domain.dtos.responses.PlanLimitExceededResponse> response =
                handler.handlePlanLimitExceeded(
                        new CustomExceptions.PlanLimitExceededException(
                                "financesIntegration", 0, null, "plano pago"));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.PAYMENT_REQUIRED);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().code()).isEqualTo("PLAN_LIMIT_EXCEEDED");
        assertThat(response.getBody().feature()).isEqualTo("financesIntegration");
        assertThat(response.getBody().limit()).isZero();
        assertThat(response.getBody().message()).isEqualTo("plano pago");
    }

}
