package com.edu.silva.common.entitlements;

import java.util.UUID;

/**
 * Fonte de entitlements de um usuário. Implementações devem ser resilientes:
 * nunca derrubar a requisição do produto quando o {@code payments} estiver
 * indisponível ou não configurado.
 */
@FunctionalInterface
public interface EntitlementsClient {

    /**
     * Entitlements efetivos do usuário. Em indisponibilidade sem cache válido,
     * retorna os valores FREE (bloqueia apenas recursos pagos).
     */
    Entitlements getEntitlements(UUID userId);
}
