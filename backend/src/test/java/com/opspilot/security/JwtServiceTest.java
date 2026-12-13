package com.opspilot.security;

import com.opspilot.domain.enums.Role;
import io.jsonwebtoken.JwtException;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class JwtServiceTest {

    private static final String SECRET = "unit-test-opspilot-jwt-secret-32-bytes-minimum";

    @Test
    void issuedTokenRoundTripsThePrincipal() {
        JwtService jwtService = new JwtService(SECRET, 30);
        SecurityUser user = new SecurityUser(42L, "engineer@opspilot.dev", "Maya Rodriguez", Role.ENGINEER, true, 7L);

        String token = jwtService.createToken(user);
        JwtService.JwtPayload payload = jwtService.parse(token);

        assertThat(payload.userId()).isEqualTo(42L);
        assertThat(payload.email()).isEqualTo("engineer@opspilot.dev");
        assertThat(payload.role()).isEqualTo(Role.ENGINEER);
        assertThat(payload.organizationId()).isEqualTo(7L);
        assertThat(payload.expiresAt()).isAfter(java.time.Instant.now());
    }

    @Test
    void tamperedTokenIsRejected() {
        JwtService jwtService = new JwtService(SECRET, 30);
        String token = jwtService.createToken(
                new SecurityUser(1L, "admin@opspilot.dev", "Avery Chen", Role.ADMIN, true, 7L));
        String tampered = token.substring(0, token.length() - 2) + "aa";

        assertThatThrownBy(() -> jwtService.parse(tampered)).isInstanceOf(JwtException.class);
    }

    @Test
    void shortSecretsAreRefusedAtStartup() {
        assertThatThrownBy(() -> new JwtService("too-short", 30))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("at least 32 bytes");
    }
}
