package com.marketapp.auth.security;

import com.marketapp.auth.entity.User;
import io.jsonwebtoken.ExpiredJwtException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class JwtUtilTest {

    private static final String SECRET = "test-jwt-secret-key-with-at-least-32-bytes!";
    private static final String OTHER_SECRET = "different-jwt-secret-key-at-least-32-bytes!";
    private static final long ONE_HOUR_MS = 3_600_000L;

    private JwtUtil jwtUtil;

    @BeforeEach
    void setUp() {
        jwtUtil = createJwtUtil(SECRET, ONE_HOUR_MS);
    }

    private JwtUtil createJwtUtil(String secret, long expirationMs) {
        JwtUtil util = new JwtUtil();
        ReflectionTestUtils.setField(util, "secret", secret);
        ReflectionTestUtils.setField(util, "expirationMs", expirationMs);
        return util;
    }

    @ParameterizedTest
    @EnumSource(User.Role.class)
    void generatesValidTokenAndExtractsAllClaims(User.Role role) {
        String token = jwtUtil.generateToken(42L, "dmitry@market.com", role);

        assertThat(jwtUtil.isTokenValid(token)).isTrue();
        assertThat(jwtUtil.extractUserId(token)).isEqualTo(42L);
        assertThat(jwtUtil.extractEmail(token)).isEqualTo("dmitry@market.com");
        assertThat(jwtUtil.extractRole(token)).isEqualTo(role.name());
    }

    @Test
    void rejectsExpiredToken() {
        JwtUtil expiredUtil = createJwtUtil(SECRET, -1_000L);
        String expiredToken = expiredUtil.generateToken(1L, "old@market.com", User.Role.USER);

        assertThat(jwtUtil.isTokenValid(expiredToken)).isFalse();
        assertThatThrownBy(() -> jwtUtil.extractEmail(expiredToken))
                .isInstanceOf(ExpiredJwtException.class);
    }

    @Test
    void rejectsTokenSignedWithDifferentSecret() {
        JwtUtil otherUtil = createJwtUtil(OTHER_SECRET, ONE_HOUR_MS);
        String foreignToken = otherUtil.generateToken(1L, "user@market.com", User.Role.ADMIN);

        assertThat(jwtUtil.isTokenValid(foreignToken)).isFalse();
    }

    @Test
    void rejectsTamperedToken() {
        String token = jwtUtil.generateToken(1L, "user@market.com", User.Role.USER);
        String[] parts = token.split("\\.");
        char lastChar = parts[1].charAt(parts[1].length() - 1);
        char flipped = (lastChar == 'a') ? 'b' : 'a';
        String tampered = parts[0] + "." + parts[1].substring(0, parts[1].length() - 1) + flipped + "." + parts[2];

        assertThat(jwtUtil.isTokenValid(tampered)).isFalse();
    }

    @Test
    void rejectsMalformedBlankAndNullTokens() {
        assertThat(jwtUtil.isTokenValid("not.a.jwt")).isFalse();
        assertThat(jwtUtil.isTokenValid("   ")).isFalse();
        assertThat(jwtUtil.isTokenValid("")).isFalse();
        assertThat(jwtUtil.isTokenValid(null)).isFalse();
    }
}