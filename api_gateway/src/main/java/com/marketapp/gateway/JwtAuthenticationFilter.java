package com.marketapp.gateway;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;

@Component
public class JwtAuthenticationFilter implements GlobalFilter, Ordered {

    private final SecretKey signingKey;

    public JwtAuthenticationFilter(@Value("${jwt.secret}") String jwtSecret) {
        this.signingKey = Keys.hmacShaKeyFor(jwtSecret.getBytes(StandardCharsets.UTF_8));
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        String authHeader = exchange.getRequest().getHeaders().getFirst(HttpHeaders.AUTHORIZATION);

        ServerHttpRequest sanitizedRequest = stripTrustedHeaders(exchange.getRequest());
        ServerWebExchange sanitizedExchange = exchange.mutate().request(sanitizedRequest).build();

        String path = sanitizedRequest.getURI().getPath();
        HttpMethod method = sanitizedRequest.getMethod();

        if (isPublicEndpoint(method, path)) {
            return chain.filter(sanitizedExchange);
        }

        if (authHeader == null || !authHeader.startsWith("Bearer ")) {
            return onError(sanitizedExchange, HttpStatus.UNAUTHORIZED);
        }

        String token = authHeader.substring(7);

        try {
            Claims claims = Jwts.parser()
                    .verifyWith(signingKey)
                    .build()
                    .parseSignedClaims(token)
                    .getPayload();

            String email = claims.getSubject();
            Long userId = claims.get("userId", Long.class);
            String role = claims.get("role", String.class);

            if (userId == null || email == null || email.isBlank() || role == null || role.isBlank()) {
                return onError(sanitizedExchange, HttpStatus.UNAUTHORIZED);
            }

            ServerHttpRequest mutatedRequest = sanitizedRequest.mutate()
                    .headers(headers -> {
                        headers.set("X-User-Id", String.valueOf(userId));
                        headers.set("X-User-Email", email);
                        headers.set("X-User-Role", role);
                    })
                    .build();

            return chain.filter(sanitizedExchange.mutate().request(mutatedRequest).build());

        } catch (Exception e) {
            return onError(sanitizedExchange, HttpStatus.UNAUTHORIZED);
        }
    }

    private ServerHttpRequest stripTrustedHeaders(ServerHttpRequest request) {
        return request.mutate()
                .headers(headers -> {
                    headers.remove(HttpHeaders.AUTHORIZATION);
                    headers.remove("X-User-Id");
                    headers.remove("X-User-Email");
                    headers.remove("X-User-Role");
                    headers.remove("X-Internal-Secret");
                })
                .build();
    }

    private boolean isPublicEndpoint(HttpMethod method, String path) {
        if (HttpMethod.OPTIONS.equals(method)) {
            return true;
        }
        if (HttpMethod.POST.equals(method)
                && (path.equals("/api/auth/register") || path.equals("/api/auth/login"))) {
            return true;
        }
        return HttpMethod.GET.equals(method)
                && (path.equals("/api/menu") || path.startsWith("/api/menu/"));
    }

    private Mono<Void> onError(ServerWebExchange exchange, HttpStatus httpStatus) {
        exchange.getResponse().setStatusCode(httpStatus);
        return exchange.getResponse().setComplete();
    }

    @Override
    public int getOrder() {
        return -1;
    }
}