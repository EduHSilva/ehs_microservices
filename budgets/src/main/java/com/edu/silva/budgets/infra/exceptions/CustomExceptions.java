package com.edu.silva.budgets.infra.exceptions;

public class CustomExceptions {
    public static class EntityNotFoundException extends RuntimeException {
        public EntityNotFoundException(String entityName, Object id) {
            super(String.format("%s não encontrado: %s", entityName, id));
        }
    }

    public static class InvalidStatusException extends RuntimeException {
        public InvalidStatusException(String message) {
            super(message);
        }

        public InvalidStatusException(String enumName, String value) {
            super(String.format("Status inválido para %s: %s", enumName, value));
        }
    }

    public static class BadRequestException extends RuntimeException {
        public BadRequestException(String message) {
            super(message);
        }
    }

    public static class ConflictException extends RuntimeException {
        public ConflictException(String message) {
            super(message);
        }
    }

    public static class GoneException extends RuntimeException {
        public GoneException(String message) {
            super(message);
        }
    }

    public static class PaymentIntegrationException extends RuntimeException {
        private final int status;

        public PaymentIntegrationException(int status, String message) {
            super(message);
            this.status = status;
        }

        public int getStatus() {
            return status;
        }
    }
}
