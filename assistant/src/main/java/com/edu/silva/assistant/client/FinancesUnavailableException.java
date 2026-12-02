package com.edu.silva.assistant.client;

/** O serviço de finanças falhou ou está indisponível. */
public class FinancesUnavailableException extends RuntimeException {

    public FinancesUnavailableException(int status) {
        super("finances returned " + status);
    }
}
