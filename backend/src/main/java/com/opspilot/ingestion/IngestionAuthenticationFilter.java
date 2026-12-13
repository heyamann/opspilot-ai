package com.opspilot.ingestion;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.opspilot.api.error.ApiError;
import com.opspilot.service.ServiceCredentialService;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.time.Instant;
import java.util.Map;

/**
 * Guards /api/ingestion/**. Ingestion never accepts user JWTs: only a service
 * credential issued through the integration screen is valid here.
 */
@Component
public class IngestionAuthenticationFilter extends OncePerRequestFilter {

    public static final String HEADER = "X-Ingestion-Key";
    public static final String AUTHENTICATED_ATTRIBUTE = "opspilot.ingestion.service";

    private static final Logger log = LoggerFactory.getLogger(IngestionAuthenticationFilter.class);

    private final ServiceCredentialService credentialService;
    private final IngestionRateLimiter rateLimiter;
    private final ObjectMapper objectMapper;
    private final long maxPayloadBytes;

    public IngestionAuthenticationFilter(
            ServiceCredentialService credentialService,
            IngestionRateLimiter rateLimiter,
            ObjectMapper objectMapper,
            @Value("${opspilot.ingestion.max-payload-bytes:262144}") long maxPayloadBytes) {
        this.credentialService = credentialService;
        this.rateLimiter = rateLimiter;
        this.objectMapper = objectMapper;
        this.maxPayloadBytes = maxPayloadBytes;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !request.getRequestURI().startsWith("/api/ingestion/");
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain) throws ServletException, IOException {

        long contentLength = request.getContentLengthLong();
        if (contentLength > maxPayloadBytes) {
            writeError(response, request, HttpStatus.PAYLOAD_TOO_LARGE, "PAYLOAD_TOO_LARGE",
                    "Payload exceeds the " + maxPayloadBytes + " byte ingestion limit");
            return;
        }

        String token = request.getHeader(HEADER);
        if (token == null || token.isBlank()) {
            // Also accept "Authorization: Bearer ops_..." for clients that cannot set custom headers.
            String authorization = request.getHeader(HttpHeaders.AUTHORIZATION);
            if (authorization != null && authorization.startsWith("Bearer ops_")) {
                token = authorization.substring(7).trim();
            }
        }

        ServiceCredentialService.AuthenticatedService authenticated = credentialService.authenticate(token);
        if (authenticated == null) {
            credentialService.recordAuthenticationFailure(token);
            writeError(response, request, HttpStatus.UNAUTHORIZED, "INVALID_INGESTION_CREDENTIAL",
                    "A valid service ingestion credential is required in the " + HEADER + " header");
            return;
        }

        if (!rateLimiter.tryAcquire(authenticated.credentialId())) {
            response.setHeader("Retry-After", "60");
            writeError(response, request, HttpStatus.TOO_MANY_REQUESTS, "INGESTION_RATE_LIMITED",
                    "Rate limit of " + rateLimiter.limitPerMinute() + " requests per minute exceeded");
            return;
        }

        request.setAttribute(AUTHENTICATED_ATTRIBUTE, authenticated);
        filterChain.doFilter(request, response);
    }

    private void writeError(
            HttpServletResponse response,
            HttpServletRequest request,
            HttpStatus status,
            String code,
            String message) throws IOException {
        response.setStatus(status.value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        ApiError error = new ApiError(
                Instant.now(), status.value(), code, message, request.getRequestURI(), Map.of(), null);
        objectMapper.writeValue(response.getOutputStream(), error);
        if (status == HttpStatus.UNAUTHORIZED) {
            log.debug("Rejected ingestion request from {}: {}", request.getRemoteAddr(), code);
        }
    }
}
