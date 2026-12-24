package com.edu.silva.gateway;

import reactor.core.publisher.Mono;

import java.util.UUID;

public interface UsersSessionClient {

    /**
     * Consulta o estado atual da sessão no serviço users. Usuário inexistente
     * (404) é representado por {@link UserSessionSnapshot#NOT_FOUND}; erros de
     * comunicação devem resultar em {@link Mono#error(Throwable)}.
     */
    Mono<UserSessionSnapshot> fetch(UUID userId);
}
