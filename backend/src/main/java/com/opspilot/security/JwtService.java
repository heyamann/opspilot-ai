package com.opspilot.security;

import com.opspilot.domain.enums.Role;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;

@Service
public class JwtService {

    private final SecretKey signingKey;
    private final long expirationMinutes;

    public JwtService(
            @Value("${opspilot.security.jwt.secret}") String secret,
            @Value("${opspilot.security.jwt.expiration-minutes}") long expirationMinutes) {
        byte[] secretBytes = secret.getBytes(StandardCharsets.UTF_8);
        if (secretBytes.length < 32) {
            throw new IllegalStateException(
                    "opspilot.security.jwt.secret must be at least 32 bytes. Set OPSPILOT_JWT_SECRET.");
        }
        this.signingKey = Keys.hmacShaKeyFor(secretBytes);
        this.expirationMinutes = expirationMinutes;
    }

    public String createToken(SecurityUser user) {
        Instant issuedAt = Instant.now();
        Instant expiresAt = issuedAt.plusSeconds(expirationMinutes * 60);
        return Jwts.builder()
                .subject(user.email())
                .claim("uid", user.id())
                .claim("role", user.role().name())
                .claim("org", user.organizationId())
                .claim("name", user.fullName())
                .issuedAt(Date.from(issuedAt))
                .expiration(Date.from(expiresAt))
                .signWith(signingKey)
                .compact();
    }

    public JwtPayload parse(String token) {
        Claims claims = Jwts.parser()
                .verifyWith(signingKey)
                .build()
                .parseSignedClaims(token)
                .getPayload();
        Object uid = claims.get("uid");
        if (!(uid instanceof Number number)) {
            throw new io.jsonwebtoken.MalformedJwtException("Token is missing the user id claim");
        }
        String role = claims.get("role", String.class);
        Object org = claims.get("org");
        return new JwtPayload(
                number.longValue(),
                claims.getSubject(),
                Role.valueOf(role),
                org instanceof Number number2 ? number2.longValue() : null,
                claims.getExpiration().toInstant());
    }

    public long expirationMinutes() {
        return expirationMinutes;
    }

    public record JwtPayload(Long userId, String email, Role role, Long organizationId, Instant expiresAt) {
    }
}
