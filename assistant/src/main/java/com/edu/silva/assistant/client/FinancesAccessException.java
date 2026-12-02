package com.edu.silva.assistant.client;

/** A conta pedida não pertence ao usuário (ou o token interno está inválido). */
public class FinancesAccessException extends RuntimeException {

    public FinancesAccessException(String message) {
        super(message);
    }
}
