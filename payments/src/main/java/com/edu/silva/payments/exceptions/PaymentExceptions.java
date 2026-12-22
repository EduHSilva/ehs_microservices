package com.edu.silva.payments.exceptions;

public class PaymentExceptions {

    private PaymentExceptions() {
    }

    public static class BadRequestException extends RuntimeException {
        public BadRequestException(String message) {
            super(message);
        }
    }

    public static class NotFoundException extends RuntimeException {
        public NotFoundException(String message) {
            super(message);
        }
    }

    public static class ConflictException extends RuntimeException {
        public ConflictException(String message) {
            super(message);
        }
    }

    public static class PaymentGatewayNotConfiguredException extends RuntimeException {
        public PaymentGatewayNotConfiguredException(String message) {
            super(message);
        }
    }

    public static class PaymentGatewayException extends RuntimeException {
        public PaymentGatewayException(String message) {
            super(message);
        }
    }

    public static class InvalidWebhookSignatureException extends RuntimeException {
        public InvalidWebhookSignatureException(String message) {
            super(message);
        }
    }

    public static class InvalidWebhookPayloadException extends RuntimeException {
        public InvalidWebhookPayloadException(String message) {
            super(message);
        }
    }

    public static class BudgetCallbackException extends RuntimeException {
        public BudgetCallbackException(String message) {
            super(message);
        }
    }
}
