package com.oneseat.booking.common;

import tools.jackson.databind.ObjectMapper;
import com.oneseat.booking.dto.error.ErrorResponse;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.Enumeration;
import java.util.UUID;

@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class CorrelationIdFilter extends OncePerRequestFilter {

    public static final String CORRELATION_ID_ATTRIBUTE = "oneseat.correlationId";
    public static final String CORRELATION_ID_MDC_KEY = "correlationId";
    private static final String HEADER_NAME = "X-Correlation-Id";

    private final ObjectMapper objectMapper;

    public CorrelationIdFilter(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String path = request.getServletPath();

        return path.startsWith("/swagger-ui/")
                || path.equals("/swagger-ui.html")
                || path.startsWith("/v3/api-docs")
                || path.startsWith("/webjars/");
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain
    ) throws ServletException, IOException {

        Enumeration<String> correlationHeaders = request.getHeaders(HEADER_NAME);
        String supplied = correlationHeaders.hasMoreElements()
                ? correlationHeaders.nextElement()
                : null;

        if (correlationHeaders.hasMoreElements()) {
            writeInvalidCorrelationIdResponse(response);
            return;
        }

        UUID correlationId;

        if (supplied == null || supplied.isBlank()) {
            correlationId = UUID.randomUUID();
        } else {
            try {
                correlationId = UUID.fromString(supplied);

                if (!correlationId.toString().equalsIgnoreCase(supplied)) {
                    throw new IllegalArgumentException("Correlation ID must be a canonical UUID.");
                }
            } catch (IllegalArgumentException exception) {
                writeInvalidCorrelationIdResponse(response);
                return;
            }
        }

        String correlationIdValue = correlationId.toString();
        request.setAttribute(CORRELATION_ID_ATTRIBUTE, correlationIdValue);
        response.setHeader(HEADER_NAME, correlationIdValue);

        MDC.put(CORRELATION_ID_MDC_KEY, correlationIdValue);
        try {
            filterChain.doFilter(request, response);
        } finally {
            MDC.remove(CORRELATION_ID_MDC_KEY);
        }
    }

    private void writeInvalidCorrelationIdResponse(HttpServletResponse response) throws IOException {
        String generated = UUID.randomUUID().toString();

        response.setHeader(HEADER_NAME, generated);
        response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);

        objectMapper.writeValue(
                response.getOutputStream(),
                new ErrorResponse(
                        "INVALID_CORRELATION_ID",
                        "X-Correlation-Id must contain a single valid UUID.",
                        generated
                )
        );
    }
}
