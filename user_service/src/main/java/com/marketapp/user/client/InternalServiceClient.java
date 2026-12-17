package com.marketapp.user.client;

import com.marketapp.user.entity.UserProfile;
import com.marketapp.user.exception.ExternalServiceException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.util.Map;

@Component
public class InternalServiceClient {

    private final RestClient restClient;
    private final String authServiceUrl;
    private final String orderServiceUrl;
    private final String internalSecret;

    public InternalServiceClient(
            @Value("${services.auth.url:http://auth-service:8080}") String authServiceUrl,
            @Value("${services.order.url:}") String orderServiceUrl,
            @Value("${internal.secret:}") String internalSecret) {
        this.restClient = RestClient.builder()
                .requestFactory(new JdkClientHttpRequestFactory())
                .build();
        this.authServiceUrl = trimTrailingSlash(authServiceUrl);
        this.orderServiceUrl = trimTrailingSlash(orderServiceUrl);
        this.internalSecret = internalSecret;
    }

    public void updateAuthUserRole(Long userId, UserProfile.Role newRole) {
        ensureSecretConfigured();
        try {
            restClient.patch()
                    .uri(authServiceUrl + "/internal/users/{id}/role", userId)
                    .header("X-Internal-Secret", internalSecret)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of("role", newRole.name()))
                    .retrieve()
                    .toBodilessEntity();
        } catch (RestClientException ex) {
            throw new ExternalServiceException("Не удалось обновить роль в auth_service", ex);
        }
    }

    public void deleteAuthUser(Long userId) {
        ensureSecretConfigured();
        try {
            restClient.delete()
                    .uri(authServiceUrl + "/internal/users/{id}", userId)
                    .header("X-Internal-Secret", internalSecret)
                    .retrieve()
                    .toBodilessEntity();
        } catch (RestClientException ex) {
            throw new ExternalServiceException("Не удалось удалить пользователя в auth_service", ex);
        }
    }

    public void deleteOrderUserData(Long userId) {
        if (orderServiceUrl == null || orderServiceUrl.isBlank()) {
            return;
        }
        ensureSecretConfigured();
        try {
            restClient.delete()
                    .uri(orderServiceUrl + "/internal/users/{id}", userId)
                    .header("X-Internal-Secret", internalSecret)
                    .retrieve()
                    .toBodilessEntity();
        } catch (RestClientException ex) {
            throw new ExternalServiceException("Не удалось удалить данные пользователя в order_service", ex);
        }
    }

    private void ensureSecretConfigured() {
        if (internalSecret == null || internalSecret.isBlank()) {
            throw new ExternalServiceException("Не настроен INTERNAL_SECRET для межсервисных запросов");
        }
    }

    private String trimTrailingSlash(String url) {
        if (url == null) {
            return "";
        }
        return url.endsWith("/") ? url.substring(0, url.length() - 1) : url;
    }
}