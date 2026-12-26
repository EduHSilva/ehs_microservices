package com.silva.edu.finances.infra.exceptions;

public class CustomExceptions {
    public static class EntityNotFoundException extends RuntimeException {
        public EntityNotFoundException(String entityName, Object id) {
            super(String.format("%s não encontrado: %s", entityName, id));
        }
    }

    public static class InvalidInstallmentsException extends RuntimeException {
        public InvalidInstallmentsException() {
            super("Para o tipo INSTALMENTS deve informar as parcelas");
        }
    }

    public static class ForbiddenException extends RuntimeException {
        public ForbiddenException(String message) {
            super(message);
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
    /**
     * Bloqueio de recurso/limite do plano (HTTP 402 PLAN_LIMIT_EXCEEDED). Para
     * features booleanas, {@code limit=0} e {@code current=null}.
     */
    public static class PlanLimitExceededException extends RuntimeException {
        private final String feature;
        private final Integer limit;
        private final Long current;

        public PlanLimitExceededException(String feature, Integer limit, Long current, String message) {
            super(message);
            this.feature = feature;
            this.limit = limit;
            this.current = current;
        }

        public String getFeature() {
            return feature;
        }

        public Integer getLimit() {
            return limit;
        }

        public Long getCurrent() {
            return current;
        }
    }

}
