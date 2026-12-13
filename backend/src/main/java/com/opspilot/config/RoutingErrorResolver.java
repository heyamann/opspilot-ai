package com.opspilot.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.opspilot.api.error.ApiError;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.servlet.HandlerExceptionResolver;
import org.springframework.web.servlet.ModelAndView;
import org.springframework.web.servlet.NoHandlerFoundException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import java.io.IOException;
import java.time.Instant;
import java.util.Map;

/**
 * Translates routing failures into the API error contract before MVC's default
 * resolvers get a chance to send an error page.
 *
 * <p>MVC raises {@link HttpRequestMethodNotSupportedException} and
 * {@link NoResourceFoundException} while looking up a handler - before a
 * {@code HandlerMethod} exists. {@code @RestControllerAdvice} cannot translate an
 * exception that has no handler method, so those cases fell through to the error
 * dispatch and surfaced as a generic 500 in a real servlet container (MockMvc hid
 * this by resolving the exception itself).</p>
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class RoutingErrorResolver implements HandlerExceptionResolver {

    private final ObjectMapper objectMapper;

    public RoutingErrorResolver(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    @Override
    public ModelAndView resolveException(
            HttpServletRequest request,
            HttpServletResponse response,
            Object handler,
            Exception exception) {

        if (exception instanceof HttpRequestMethodNotSupportedException notSupported) {
            if (notSupported.getSupportedHttpMethods() != null) {
                String allow = notSupported.getSupportedHttpMethods().stream()
                        .map(HttpMethod::name)
                        .sorted()
                        .reduce((left, right) -> left + ", " + right)
                        .orElse("");
                if (!allow.isEmpty()) {
                    response.setHeader("Allow", allow);
                }
            }
            return write(request, response, HttpStatus.METHOD_NOT_ALLOWED,
                    "METHOD_NOT_ALLOWED",
                    "This HTTP method is not supported for the requested endpoint");
        }

        if (exception instanceof NoResourceFoundException || exception instanceof NoHandlerFoundException) {
            return write(request, response, HttpStatus.NOT_FOUND,
                    "API_NOT_FOUND",
                    "The requested API endpoint does not exist");
        }

        return null;
    }

    private ModelAndView write(
            HttpServletRequest request,
            HttpServletResponse response,
            HttpStatus status,
            String code,
            String message) {
        try {
            response.setStatus(status.value());
            response.setContentType(MediaType.APPLICATION_JSON_VALUE);
            response.setCharacterEncoding("UTF-8");
            objectMapper.writeValue(response.getOutputStream(), new ApiError(
                    Instant.now(),
                    status.value(),
                    code,
                    message,
                    request.getRequestURI(),
                    Map.of(),
                    MDC.get("requestId")));
        } catch (IOException exception) {
            return null;
        }
        return new ModelAndView();
    }
}
