package com.oneseat.booking.common;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.oneseat.booking.dto.error.ErrorResponse;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import java.io.IOException;
import java.util.UUID;

@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class CorrelationIdFilter extends OncePerRequestFilter {
    public static final String CORRELATION_ID_ATTRIBUTE = "oneseat.correlationId";
    private static final String HEADER_NAME = "X-Correlation-Id";
    private final ObjectMapper objectMapper;

    public CorrelationIdFilter(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
            FilterChain filterChain) throws ServletException, IOException {
        String supplied = request.getHeader(HEADER_NAME);
        UUID correlationId;
        try {
            correlationId = UUID.fromString(supplied);
            if (!correlationId.toString().equalsIgnoreCase(supplied)) {
                throw new IllegalArgumentException("Correlation ID must be a UUID.");
            }
        } catch (IllegalArgumentException | NullPointerException exception) {
            String generated = UUID.randomUUID().toString();
            response.setHeader(HEADER_NAME, generated);
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            response.setContentType(MediaType.APPLICATION_JSON_VALUE);
            objectMapper.writeValue(response.getOutputStream(), new ErrorResponse(
                    "INVALID_CORRELATION_ID", "A valid UUID X-Correlation-Id header is required.", generated));
            return;
        }
        request.setAttribute(CORRELATION_ID_ATTRIBUTE, correlationId.toString());
        response.setHeader(HEADER_NAME, correlationId.toString());
        filterChain.doFilter(request, response);
    }
}
