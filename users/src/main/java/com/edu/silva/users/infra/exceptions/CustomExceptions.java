package com.edu.silva.users.infra.exceptions;

public class CustomExceptions {
    public static class AccountNotActiveException extends RuntimeException {
        public AccountNotActiveException() {
            super("Usuário não está apto a autenticar");
        }
    }

    public static class AppAccessDeniedException extends RuntimeException {
        public AppAccessDeniedException(String app) {
            super("Usuário não possui acesso à aplicação " + app);
        }
    }

    public static class InvalidTokenException extends RuntimeException {
        public InvalidTokenException() {
            super("Token inválido ou expirado");
        }
    }

    public static class EmailAlreadyExistsException extends RuntimeException {
        public EmailAlreadyExistsException(String email) {
            super("E-mail indisponível");
        }
    }

    public static class InvalidRoleException extends RuntimeException {
        public InvalidRoleException(String message) {
            super(message);
        }
    }

    public static class InvalidStatusException extends RuntimeException {
        public InvalidStatusException(String message) {
            super(message);
        }
    }

    public static class InvalidPasswordException extends RuntimeException {
        public InvalidPasswordException(String message) {
            super(message);
        }
    }

    public static class InvalidGmailTokenException extends RuntimeException {
        public InvalidGmailTokenException(String message) {
            super(message);
        }
    }

    public static class GoogleAccountNotLinkedException extends RuntimeException {
        public GoogleAccountNotLinkedException() {
            super("Conta Google não vinculada. Entre com e-mail e senha e vincule o Google no seu perfil.");
        }
    }

    public static class GoogleLinkRequiredException extends RuntimeException {
        public static final String CODE = "GOOGLE_LINK_REQUIRED";

        public GoogleLinkRequiredException() {
            super("Já existe uma conta com este e-mail. Confirme sua senha para vincular o Google e entrar.");
        }
    }

    public static class EntityNotFoundException extends RuntimeException {
        public EntityNotFoundException(String entityName, Object id) {
            String label = switch (entityName) {
                case "User" -> "Usuário";
                case "Company" -> "Empresa";
                case "Worker" -> "Profissional";
                default -> entityName;
            };
            super(id == null ? String.format("%s não encontrado", label) : String.format("%s não encontrado: %s", label, id));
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
}
