package com.opspilot.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.opspilot.api.error.ApiError;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.MDC;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.servlet.HandlerExecutionChain;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;
import org.springframework.web.servlet.resource.ResourceHttpRequestHandler;

import java.io.IOException;
import java.time.Instant;
import java.util.Map;

/**
 * Resolves the handler for /api/** before the security chain runs, so an unknown
 * API path is reported as 404 instead of being masked by the authentication
 * requirement (401). The filter writes the same ApiError shape the
 * {@link com.opspilot.api.error.GlobalExceptionHandler} uses and never reveals
 * handler names, stack traces or other internal details.
 *
 * <p>This also closes the case where an authenticated request to a path with a
 * trailing slash fell through to the static-resource handler and surfaced as a
 * 500 "No static resource" error.</p>
 *
 * <p>An unsupported method on an existing path is answered here too. MVC raises
 * {@link HttpRequestMethodNotSupportedException} while resolving the handler,
 * before a {@code HandlerMethod} exists, so {@code @RestControllerAdvice} cannot
 * translate it and the container eventually reported a generic 500. Resolving it
 * in this filter produces the intended 405 with an {@code Allow} header and the
 * standard error body.</p>
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 10)
public class ApiNotFoundFilter extends OncePerRequestFilter {

    private final ObjectProvider<RequestMappingHandlerMapping> handlerMappings;
    private final ObjectMapper objectMapper;

    public ApiNotFoundFilter(
            @Qualifier("requestMappingHandlerMapping")
            ObjectProvider<RequestMappingHandlerMapping> handlerMappings,
            ObjectMapper objectMapper) {
        this.handlerMappings = handlerMappings;
        this.objectMapper = objectMapper;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String uri = request.getRequestURI();
        return !uri.startsWith("/api/") || "OPTIONS".equalsIgnoreCase(request.getMethod());
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain) throws ServletException, IOException {

        RequestMappingHandlerMapping mapping = handlerMappings.getIfAvailable();
        if (mapping == null) {
            // MVC is not initialised yet; let the normal chain decide.
            filterChain.doFilter(request, response);
            return;
        }

        HandlerExecutionChain chain;
        try {
            chain = mapping.getHandler(request);
        } catch (HttpRequestMethodNotSupportedException exception) {
            writeMethodNotAllowed(request, response, exception);
            return;
        } catch (Exception exception) {
            // Anything else is left to MVC so it keeps its own semantics.
            filterChain.doFilter(request, response);
            return;
        }

        // An unmatched path can still resolve to the static-resource handler.
        if (chain == null || chain.getHandler() instanceof ResourceHttpRequestHandler) {
            writeNotFound(request, response);
            return;
        }
        filterChain.doFilter(request, response);
    }

    private void writeNotFound(HttpServletRequest request, HttpServletResponse response) throws IOException {
        response.setStatus(HttpStatus.NOT_FOUND.value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding("UTF-8");
        ApiError error = new ApiError(
                Instant.now(),
                HttpStatus.NOT_FOUND.value(),
                "API_NOT_FOUND",
                "The requested API endpoint does not exist",
                request.getRequestURI(),
                Map.of(),
                MDC.get("requestId"));
        objectMapper.writeValue(response.getOutputStream(), error);
    }

    private void writeMethodNotAllowed(
            HttpServletRequest request,
            HttpServletResponse response,
            HttpRequestMethodNotSupportedException exception) throws IOException {
        if (exception.getSupportedHttpMethods() != null) {
            String allow = exception.getSupportedHttpMethods().stream()
                    .map(HttpMethod::name)
                    .sorted()
                    .reduce((left, right) -> left + ", " + right)
                    .orElse("");
            if (!allow.isEmpty()) {
                response.setHeader("Allow", allow);
            }
        }
        response.setStatus(HttpStatus.METHOD_NOT_ALLOWED.value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding("UTF-8");
        ApiError error = new ApiError(
                Instant.now(),
                HttpStatus.METHOD_NOT_ALLOWED.value(),
                "METHOD_NOT_ALLOWED",
                "This HTTP method is not supported for the requested endpoint",
                request.getRequestURI(),
                Map.of(),
                MDC.get("requestId"));
        objectMapper.writeValue(response.getOutputStream(), error);
    }
}
