package com.silva.edu.finances.infra.exceptions;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.server.ResponseStatusException;

import static org.assertj.core.api.Assertions.assertThat;

class GlobalExceptionsHandlerTest {

    private final GlobalExceptionsHandler handler = new GlobalExceptionsHandler();

    @Test
    void mapsEntityNotFoundTo404() {
        ResponseEntity<com.edu.silva.common.DefaultResponse<Void>> response =
                handler.handleEntityNotFound(new CustomExceptions.EntityNotFoundException("Category", "abc"));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().getMessage()).isEqualTo("Category não encontrado: abc");
    }

    @Test
    void mapsInvalidInstallmentsTo400() {
        ResponseEntity<com.edu.silva.common.DefaultResponse<Void>> response =
                handler.handleBadRequest(new CustomExceptions.InvalidInstallmentsException());

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(response.getBody().getMessage()).isEqualTo("Invalid request");
    }

    @Test
    void mapsIllegalArgumentTo400() {
        ResponseEntity<com.edu.silva.common.DefaultResponse<Void>> response =
                handler.handleBadRequest(new IllegalArgumentException("bad argument"));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(response.getBody().getMessage()).isEqualTo("Invalid request");
    }

    @Test
    void mapsForbiddenTo403() {
        ResponseEntity<com.edu.silva.common.DefaultResponse<Void>> response =
                handler.handleForbidden(new CustomExceptions.ForbiddenException("No access"));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(response.getBody().getMessage()).isEqualTo("No access");
    }

    @Test
    void mapsConflictTo409() {
        ResponseEntity<com.edu.silva.common.DefaultResponse<Void>> response =
                handler.handleConflict(new CustomExceptions.ConflictException("Already exists"));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(response.getBody().getMessage()).isEqualTo("Already exists");
    }

    @Test
    void mapsResponseStatusExceptionWithReason() {
        ResponseEntity<com.edu.silva.common.DefaultResponse<Void>> response =
                handler.handleResponseStatus(new ResponseStatusException(HttpStatus.FORBIDDEN, "Invalid internal token"));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(response.getBody().getMessage()).isEqualTo("Invalid internal token");
    }

    @Test
    void mapsResponseStatusExceptionWithoutReasonToStatusCode() {
        ResponseEntity<com.edu.silva.common.DefaultResponse<Void>> response =
                handler.handleResponseStatus(new ResponseStatusException(HttpStatus.NOT_FOUND));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(response.getBody().getMessage()).isEqualTo("404 NOT_FOUND");
    }

    @Test
    void mapsResponseStatusExceptionWithBlankReasonToStatusCode() {
        ResponseEntity<com.edu.silva.common.DefaultResponse<Void>> response =
                handler.handleResponseStatus(new ResponseStatusException(HttpStatus.UNAUTHORIZED, "  "));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(response.getBody().getMessage()).isEqualTo("401 UNAUTHORIZED");
    }

    @Test
    void mapsUnexpectedRuntimeExceptionTo500() {
        ResponseEntity<com.edu.silva.common.DefaultResponse<Void>> response =
                handler.handleGeneric(new RuntimeException("boom"));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.INTERNAL_SERVER_ERROR);
        assertThat(response.getBody().getMessage()).isEqualTo("Internal server error");
    }

    @Test
    void mapsPlanLimitExceededTo402WithContractBody() {
        ResponseEntity<com.silva.edu.finances.domain.dtos.response.PlanLimitExceededResponse> response =
                handler.handlePlanLimitExceeded(new CustomExceptions.PlanLimitExceededException(
                        "accountsPf", 1, 1L, "Limite de contas PF atingido"));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.PAYMENT_REQUIRED);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().code()).isEqualTo("PLAN_LIMIT_EXCEEDED");
        assertThat(response.getBody().feature()).isEqualTo("accountsPf");
        assertThat(response.getBody().limit()).isEqualTo(1);
        assertThat(response.getBody().current()).isEqualTo(1L);
        assertThat(response.getBody().message()).isEqualTo("Limite de contas PF atingido");
    }

    @Test
    void mapsBooleanFeaturePlanLimitTo402WithZeroLimitAndNullCurrent() {
        ResponseEntity<com.silva.edu.finances.domain.dtos.response.PlanLimitExceededResponse> response =
                handler.handlePlanLimitExceeded(new CustomExceptions.PlanLimitExceededException(
                        "transfers", 0, null, "Transferências apenas no plano pago"));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.PAYMENT_REQUIRED);
        assertThat(response.getBody().feature()).isEqualTo("transfers");
        assertThat(response.getBody().limit()).isZero();
        assertThat(response.getBody().current()).isNull();
        assertThat(response.getBody().code()).isEqualTo("PLAN_LIMIT_EXCEEDED");
    }
}
