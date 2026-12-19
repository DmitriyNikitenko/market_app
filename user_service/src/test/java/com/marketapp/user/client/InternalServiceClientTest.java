package com.marketapp.user.client;

import com.marketapp.user.entity.UserProfile.Role;
import com.marketapp.user.exception.ExternalServiceException;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class InternalServiceClientTest {

    private HttpServer server;
    private String baseUrl;

    private final AtomicReference<String> capturedMethod = new AtomicReference<>();
    private final AtomicReference<String> capturedPath = new AtomicReference<>();
    private final AtomicReference<String> capturedSecret = new AtomicReference<>();
    private final AtomicReference<String> capturedBody = new AtomicReference<>();
    private final AtomicInteger responseStatus = new AtomicInteger(204);
    private final AtomicInteger requestCount = new AtomicInteger(0);

    @BeforeEach
    void setUp() throws IOException {
        server = HttpServer.create(new InetSocketAddress(0), 0);
        server.createContext("/", exchange -> {
            requestCount.incrementAndGet();
            capturedMethod.set(exchange.getRequestMethod());
            capturedPath.set(exchange.getRequestURI().getPath());
            capturedSecret.set(exchange.getRequestHeaders().getFirst("X-Internal-Secret"));
            capturedBody.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            exchange.sendResponseHeaders(responseStatus.get(), -1);
            exchange.close();
        });
        server.start();
        baseUrl = "http://localhost:" + server.getAddress().getPort();
    }

    @AfterEach
    void tearDown() {
        if (server != null) {
            server.stop(0);
        }
    }

    @Test
    void updateAuthUserRole_sendsPatchWithSecretAndRoleJson() {
        // Передаём URL с завершающим "/" чтобы проверить trimTrailingSlash
        InternalServiceClient client = new InternalServiceClient(baseUrl + "/", baseUrl, "super-secret");

        client.updateAuthUserRole(42L, Role.ADMIN);

        assertThat(capturedMethod.get()).isEqualTo("PATCH");
        assertThat(capturedPath.get()).isEqualTo("/internal/users/42/role");
        assertThat(capturedSecret.get()).isEqualTo("super-secret");
        assertThat(capturedBody.get()).isEqualTo("{\"role\":\"ADMIN\"}");
    }

    @Test
    void deleteAuthUser_sendsDeleteWithSecret() {
        InternalServiceClient client = new InternalServiceClient(baseUrl, baseUrl, "super-secret");

        client.deleteAuthUser(7L);

        assertThat(capturedMethod.get()).isEqualTo("DELETE");
        assertThat(capturedPath.get()).isEqualTo("/internal/users/7");
        assertThat(capturedSecret.get()).isEqualTo("super-secret");
    }

    @Test
    void deleteOrderUserData_sendsDeleteWithSecret() {
        responseStatus.set(200);
        InternalServiceClient client = new InternalServiceClient(baseUrl, baseUrl + "/", "super-secret");

        client.deleteOrderUserData(15L);

        assertThat(capturedMethod.get()).isEqualTo("DELETE");
        assertThat(capturedPath.get()).isEqualTo("/internal/users/15");
        assertThat(capturedSecret.get()).isEqualTo("super-secret");
    }

    @Test
    void deleteOrderUserData_skipsHttpCallWhenOrderUrlIsBlank() {
        InternalServiceClient client = new InternalServiceClient(baseUrl, "   ", "super-secret");

        client.deleteOrderUserData(15L);

        assertThat(requestCount.get()).isZero();
    }

    @Test
    void updateAuthUserRole_throwsWhenInternalSecretNotConfigured() {
        InternalServiceClient client = new InternalServiceClient(baseUrl, baseUrl, "  ");

        assertThatThrownBy(() -> client.updateAuthUserRole(42L, Role.STAFF))
                .isInstanceOf(ExternalServiceException.class)
                .hasMessageContaining("INTERNAL_SECRET");
        assertThat(requestCount.get()).isZero();
    }

    @Test
    void deleteAuthUser_throwsExternalServiceExceptionOn403() {
        responseStatus.set(403);
        InternalServiceClient client = new InternalServiceClient(baseUrl, baseUrl, "wrong-secret");

        assertThatThrownBy(() -> client.deleteAuthUser(7L))
                .isInstanceOf(ExternalServiceException.class)
                .hasMessageContaining("auth_service");
    }

    @Test
    void deleteOrderUserData_throwsExternalServiceExceptionOn500() {
        responseStatus.set(500);
        InternalServiceClient client = new InternalServiceClient(baseUrl, baseUrl, "super-secret");

        assertThatThrownBy(() -> client.deleteOrderUserData(7L))
                .isInstanceOf(ExternalServiceException.class)
                .hasMessageContaining("order_service");
    }
}