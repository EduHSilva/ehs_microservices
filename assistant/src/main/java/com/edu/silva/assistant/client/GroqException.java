package com.edu.silva.assistant.client;

/** Falha ao chamar a Groq; status HTTP e mensagem sem dados sensíveis. */
public class GroqException extends RuntimeException {

    private final int status;

    public GroqException(int status, String message) {
        super(message);
        this.status = status;
    }

    public int status() {
        return status;
    }

    public boolean retryable() {
        return status == 429;
    }
}
