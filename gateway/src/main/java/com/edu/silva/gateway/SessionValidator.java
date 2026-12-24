package com.edu.silva.gateway;

import reactor.core.publisher.Mono;

import java.util.UUID;

public interface SessionValidator {

    Mono<SessionValidationResult> validate(UUID userId, int tokenVersion);
}
