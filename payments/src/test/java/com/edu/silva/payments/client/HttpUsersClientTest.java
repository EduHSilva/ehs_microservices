package com.edu.silva.payments.client;

import com.edu.silva.payments.exceptions.PaymentExceptions;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class HttpUsersClientTest {

    private HttpServer server;
    private final AtomicInteger status = new AtomicInteger(200);
    private final AtomicReference<String> tokenHeader = new AtomicReference<>();
    private final AtomicReference<String> query = new AtomicReference<>();
    private final AtomicReference<String> responseBody = new AtomicReference<>();

    @BeforeEach
    void startServer() throws IOException {
        status.set(200);
        tokenHeader.set(null);
        query.set(null);
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", this::handle);
        server.start();
    }

    @AfterEach
    void stopServer() {
        if (server != null) {
            server.stop(0);
        }
    }

    private void handle(HttpExchange exchange) throws IOException {
        tokenHeader.set(exchange.getRequestHeaders().getFirst("X-Internal-Token"));
        query.set(exchange.getRequestURI().getQuery());
        byte[] body = (responseBody.get() == null ? "" : responseBody.get())
                .getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", "application/json");
        exchange.sendResponseHeaders(status.get(), body.length);
        exchange.getResponseBody().write(body);
        exchange.close();
    }

    private String baseUrl() {
        return "http://127.0.0.1:" + server.getAddress().getPort() + "/";
    }

    @Test
    void shouldFetchAndParseProfilesWithInternalToken() {
        UUID id = UUID.randomUUID();
        UUID missing = UUID.randomUUID();
        responseBody.set("""
                {"message":"Profiles successfully retrieved","data":[
                  {"id":"%s","username":"maria","email":"maria@example.com","roles":["USER","ADMIN"],"status":"ACTIVE"}
                ]}
                """.formatted(id));
        HttpUsersClient client = new HttpUsersClient(new ObjectMapper(), baseUrl(), "secret-token");

        Map<UUID, UserProfile> profiles = client.findProfiles(List.of(id, missing));

        assertThat(profiles).containsOnlyKeys(id);
        UserProfile profile = profiles.get(id);
        assertThat(profile.username()).isEqualTo("maria");
        assertThat(profile.email()).isEqualTo("maria@example.com");
        assertThat(profile.roles()).containsExactly("USER", "ADMIN");
        assertThat(profile.status()).isEqualTo("ACTIVE");
        assertThat(tokenHeader.get()).isEqualTo("secret-token");
        assertThat(query.get()).isEqualTo("ids=" + id + "," + missing);
    }

    @Test
    void shouldReturnEmptyWithoutHttpCallWhenIdsEmpty() {
        HttpUsersClient client = new HttpUsersClient(new ObjectMapper(), baseUrl(), "secret-token");

        assertThat(client.findProfiles(List.of())).isEmpty();
        assertThat(tokenHeader.get()).isNull();
    }

    @Test
    void shouldFailWhenInternalTokenMissing() {
        HttpUsersClient client = new HttpUsersClient(new ObjectMapper(), baseUrl(), " ");

        assertThatThrownBy(() -> client.findProfiles(List.of(UUID.randomUUID())))
                .isInstanceOf(PaymentExceptions.UsersClientException.class);
        assertThat(tokenHeader.get()).isNull();
    }

    @Test
    void shouldFailOnNonSuccessStatus() {
        status.set(503);
        HttpUsersClient client = new HttpUsersClient(new ObjectMapper(), baseUrl(), "secret-token");

        assertThatThrownBy(() -> client.findProfiles(List.of(UUID.randomUUID())))
                .isInstanceOf(PaymentExceptions.UsersClientException.class);
    }

    @Test
    void shouldFailOnMalformedResponse() {
        responseBody.set("not-json");
        HttpUsersClient client = new HttpUsersClient(new ObjectMapper(), baseUrl(), "secret-token");

        assertThatThrownBy(() -> client.findProfiles(List.of(UUID.randomUUID())))
                .isInstanceOf(PaymentExceptions.UsersClientException.class);
    }

    @Test
    void shouldFailOnCommunicationError() {
        HttpUsersClient client = new HttpUsersClient(
                new ObjectMapper(), "http://127.0.0.1:1", "secret-token");

        assertThatThrownBy(() -> client.findProfiles(List.of(UUID.randomUUID())))
                .isInstanceOf(PaymentExceptions.UsersClientException.class);
    }
}
