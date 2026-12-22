package com.silva.edu.finances.infra.integration;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class UsersServiceClientTest {

    private MockRestServiceServer server;
    private UsersServiceClient usersClient;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder().baseUrl("http://localhost");
        server = MockRestServiceServer.bindTo(builder).build();
        usersClient = new UsersServiceClient("http://localhost", "internal-token");
        ReflectionTestUtils.setField(usersClient, "client", builder.build());
    }

    @Test
    void returnsEmptyWhenBaseUrlIsNotConfigured() {
        UsersServiceClient disabled = new UsersServiceClient("  ", "token");

        assertThat(disabled.findById(UUID.randomUUID())).isEmpty();
        assertThat(disabled.findByEmail("user@example.com")).isEmpty();
    }

    @Test
    void returnsEmptyForInvalidInputs() {
        assertThat(usersClient.findById(null)).isEmpty();
        assertThat(usersClient.findByEmail(null)).isEmpty();
        assertThat(usersClient.findByEmail("   ")).isEmpty();
        server.verify();
    }

    @Test
    void findsProfileById() {
        UUID id = UUID.randomUUID();
        server.expect(requestTo("http://localhost/internal/profiles?ids=" + id))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess("""
                        {"message":"ok","data":[{"id":"%s","username":"Maria","email":"maria@example.com"}]}
                        """.formatted(id), MediaType.APPLICATION_JSON));

        Optional<UsersServiceClient.Profile> profile = usersClient.findById(id);

        assertThat(profile).isPresent();
        assertThat(profile.get().id()).isEqualTo(id.toString());
        assertThat(profile.get().username()).isEqualTo("Maria");
        assertThat(profile.get().email()).isEqualTo("maria@example.com");
        server.verify();
    }

    @Test
    void returnsEmptyWhenIdLookupHasNoData() {
        UUID id = UUID.randomUUID();
        server.expect(requestTo("http://localhost/internal/profiles?ids=" + id))
                .andRespond(withSuccess("""
                        {"message":"ok","data":[]}
                        """, MediaType.APPLICATION_JSON));

        assertThat(usersClient.findById(id)).isEmpty();
        server.verify();
    }

    @Test
    void returnsEmptyWhenIdLookupFails() {
        UUID id = UUID.randomUUID();
        server.expect(requestTo("http://localhost/internal/profiles?ids=" + id))
                .andRespond(withStatus(HttpStatus.INTERNAL_SERVER_ERROR));

        assertThat(usersClient.findById(id)).isEmpty();
        server.verify();
    }

    @Test
    void returnsEmptyWhenIdLookupIsUnreachable() {
        UUID id = UUID.randomUUID();
        server.expect(requestTo("http://localhost/internal/profiles?ids=" + id))
                .andRespond(invocation -> {
                    throw new java.io.IOException("connection refused");
                });

        assertThat(usersClient.findById(id)).isEmpty();
        server.verify();
    }

    @Test
    void findsProfileByEmailNormalizingInput() {
        server.expect(requestTo("http://localhost/internal/profiles/by-email?email=maria%40example.com"))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess("""
                        {"message":"ok","data":{"id":"u-1","username":"Maria","email":"maria@example.com"}}
                        """, MediaType.APPLICATION_JSON));

        Optional<UsersServiceClient.Profile> profile = usersClient.findByEmail("  Maria@Example.com ");

        assertThat(profile).isPresent();
        assertThat(profile.get().email()).isEqualTo("maria@example.com");
        server.verify();
    }

    @Test
    void returnsEmptyWhenEmailProfileIsNotFound() {
        server.expect(requestTo("http://localhost/internal/profiles/by-email?email=missing%40example.com"))
                .andRespond(withStatus(HttpStatus.NOT_FOUND));

        assertThat(usersClient.findByEmail("missing@example.com")).isEmpty();
        server.verify();
    }

    @Test
    void returnsEmptyWhenEmailLookupFailsWithServerError() {
        server.expect(requestTo("http://localhost/internal/profiles/by-email?email=maria%40example.com"))
                .andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE));

        assertThat(usersClient.findByEmail("maria@example.com")).isEmpty();
        server.verify();
    }

    @Test
    void returnsEmptyWhenEmailBodyIsNull() {
        server.expect(requestTo("http://localhost/internal/profiles/by-email?email=maria%40example.com"))
                .andRespond(withSuccess("""
                        {"message":"ok","data":null}
                        """, MediaType.APPLICATION_JSON));

        assertThat(usersClient.findByEmail("maria@example.com")).isEmpty();
        server.verify();
    }
}
