package com.edu.silva.gateway;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.reactive.function.client.ClientRequest;
import org.springframework.web.reactive.function.client.ClientResponse;
import org.springframework.web.reactive.function.client.ExchangeFunction;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Mono;

import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class HttpUsersSessionClientTest {

    private static final UUID USER = UUID.fromString("11111111-1111-1111-1111-111111111111");

    private HttpUsersSessionClient client(String token, ExchangeFunction exchange) {
        WebClient.Builder builder = WebClient.builder().exchangeFunction(exchange);
        return new HttpUsersSessionClient(builder, "http://users:8181", token, 2000);
    }

    @Test
    void shouldParseSessionAndSendInternalToken() {
        AtomicReference<ClientRequest> captured = new AtomicReference<>();
        ExchangeFunction exchange = request -> {
            captured.set(request);
            return Mono.just(ClientResponse.create(HttpStatus.OK)
                    .header("Content-Type", "application/json")
                    .body("""
                            {"message":"ok","data":{"id":"11111111-1111-1111-1111-111111111111","status":"OK","tokenVersion":4}}
                            """)
                    .build());
        };

        UserSessionSnapshot snapshot = client("secret", exchange).fetch(USER).block();

        assertThat(snapshot).isEqualTo(new UserSessionSnapshot("OK", 4));
        assertThat(captured.get().headers().getFirst("X-Internal-Token")).isEqualTo("secret");
        assertThat(captured.get().url().getPath()).isEqualTo("/internal/sessions/" + USER);
    }

    @Test
    void shouldMapNotFoundToNotfoundSnapshot() {
        ExchangeFunction exchange = request -> Mono.just(
                ClientResponse.create(HttpStatus.NOT_FOUND).build());

        UserSessionSnapshot snapshot = client("secret", exchange).fetch(USER).block();

        assertThat(snapshot).isEqualTo(UserSessionSnapshot.NOT_FOUND);
    }

    @Test
    void shouldErrorOnServerFailure() {
        ExchangeFunction exchange = request -> Mono.just(
                ClientResponse.create(HttpStatus.INTERNAL_SERVER_ERROR).build());

        assertThatThrownBy(() -> client("secret", exchange).fetch(USER).block())
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void shouldErrorWhenInternalTokenIsMissing() {
        ExchangeFunction exchange = request -> Mono.error(new AssertionError("não deve chamar users"));

        assertThatThrownBy(() -> client("  ", exchange).fetch(USER).block())
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void shouldErrorOnInvalidPayload() {
        ExchangeFunction exchange = request -> Mono.just(ClientResponse.create(HttpStatus.OK)
                .header("Content-Type", "application/json")
                .body("{\"data\":{\"status\":\"OK\"}}")
                .build());

        assertThatThrownBy(() -> client("secret", exchange).fetch(USER).block())
                .isInstanceOf(IllegalStateException.class);
    }
}
