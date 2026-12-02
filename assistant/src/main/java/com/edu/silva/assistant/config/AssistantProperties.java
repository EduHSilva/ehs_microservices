package com.edu.silva.assistant.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Configuração do assistente. Modelo, timeouts e limite de mensagens variam por
 * ambiente; a chave da Groq nunca deve ser commitada.
 */
@ConfigurationProperties(prefix = "assistant")
public record AssistantProperties(
        Groq groq,
        String financesUrl,
        String internalToken,
        Quota quota) {

    public record Groq(String apiKey, String baseUrl, String model, String fallbackModel,
                       int maxOutputTokens) {
    }

    public record Quota(int perUserDaily, int globalDaily) {
    }
}
