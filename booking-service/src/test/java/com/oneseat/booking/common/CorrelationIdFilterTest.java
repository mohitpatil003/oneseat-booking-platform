package com.oneseat.booking.common;

import tools.jackson.databind.ObjectMapper;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CorrelationIdFilterTest {

    private static final String CORRELATION_ID = "550e8400-e29b-41d4-a716-446655440000";

    private final CorrelationIdFilter filter = new CorrelationIdFilter(new ObjectMapper());

    @AfterEach
    void clearMdc() {
        MDC.remove(CorrelationIdFilter.CORRELATION_ID_MDC_KEY);
    }

    @Test
    void shouldGenerateCorrelationIdWhenHeaderIsMissingAndExposeItDuringRequest() throws Exception {
        MockHttpServletRequest request = request("/events");
        MockHttpServletResponse response = new MockHttpServletResponse();
        AtomicReference<String> observedMdcValue = new AtomicReference<>();

        filter.doFilter(request, response,
                (servletRequest, servletResponse) ->
                        observedMdcValue.set(MDC.get(CorrelationIdFilter.CORRELATION_ID_MDC_KEY)));

        String generatedId = response.getHeader("X-Correlation-Id");

        assertNotNull(generatedId);
        assertEquals(UUID.fromString(generatedId).toString(), generatedId);
        assertEquals(generatedId, request.getAttribute(CorrelationIdFilter.CORRELATION_ID_ATTRIBUTE));
        assertEquals(generatedId, observedMdcValue.get());
        assertNull(MDC.get(CorrelationIdFilter.CORRELATION_ID_MDC_KEY));
    }

    @Test
    void shouldPreserveValidIncomingCorrelationId() throws Exception {
        MockHttpServletRequest request = request("/events");
        request.addHeader("X-Correlation-Id", CORRELATION_ID);
        MockHttpServletResponse response = new MockHttpServletResponse();
        AtomicReference<String> observedMdcValue = new AtomicReference<>();

        filter.doFilter(request, response,
                (servletRequest, servletResponse) ->
                        observedMdcValue.set(MDC.get(CorrelationIdFilter.CORRELATION_ID_MDC_KEY)));

        assertEquals(CORRELATION_ID, response.getHeader("X-Correlation-Id"));
        assertEquals(CORRELATION_ID,
                request.getAttribute(CorrelationIdFilter.CORRELATION_ID_ATTRIBUTE));
        assertEquals(CORRELATION_ID, observedMdcValue.get());
        assertNull(MDC.get(CorrelationIdFilter.CORRELATION_ID_MDC_KEY));
    }

    @Test
    void shouldRejectInvalidCorrelationIdWithoutInvokingTheChain() throws Exception {
        MockHttpServletRequest request = request("/events");
        request.addHeader("X-Correlation-Id", "not-a-uuid");
        MockHttpServletResponse response = new MockHttpServletResponse();
        AtomicBoolean chainInvoked = new AtomicBoolean(false);

        filter.doFilter(request, response,
                (servletRequest, servletResponse) -> chainInvoked.set(true));

        assertEquals(400, response.getStatus());
        assertTrue(response.getContentAsString().contains("INVALID_CORRELATION_ID"));
        assertNotNull(response.getHeader("X-Correlation-Id"));
        assertFalse(chainInvoked.get());
    }

    @Test
    void shouldRejectDuplicateCorrelationIdHeadersWithoutInvokingTheChain() throws Exception {
        MockHttpServletRequest request = request("/events");
        request.addHeader("X-Correlation-Id", CORRELATION_ID);
        request.addHeader("X-Correlation-Id", "650e8400-e29b-41d4-a716-446655440000");
        MockHttpServletResponse response = new MockHttpServletResponse();
        AtomicBoolean chainInvoked = new AtomicBoolean(false);

        filter.doFilter(request, response,
                (servletRequest, servletResponse) -> chainInvoked.set(true));

        assertEquals(400, response.getStatus());
        assertTrue(response.getContentAsString().contains("INVALID_CORRELATION_ID"));
        assertFalse(chainInvoked.get());
    }

    @Test
    void shouldClearMdcWhenRequestProcessingThrowsException() {
        MockHttpServletRequest request = request("/events");
        request.addHeader("X-Correlation-Id", CORRELATION_ID);
        MockHttpServletResponse response = new MockHttpServletResponse();

        assertThrows(ServletException.class, () ->
                filter.doFilter(request, response, (servletRequest, servletResponse) -> {
                    assertEquals(CORRELATION_ID,
                            MDC.get(CorrelationIdFilter.CORRELATION_ID_MDC_KEY));
                    throw new ServletException("Simulated request failure");
                }));

        assertNull(MDC.get(CorrelationIdFilter.CORRELATION_ID_MDC_KEY));
    }

    @Test
    void shouldAllowSwaggerUiWithoutCorrelationId() throws Exception {
        assertDocumentationRequestIsAllowed("/swagger-ui/index.html");
    }

    @Test
    void shouldAllowOpenApiDocumentationWithoutCorrelationId() throws Exception {
        assertDocumentationRequestIsAllowed("/v3/api-docs/swagger-config");
    }

    @Test
    void shouldApplyFilterToBusinessApiRequests() throws Exception {
        MockHttpServletRequest request = request("/events");
        MockHttpServletResponse response = new MockHttpServletResponse();
        AtomicBoolean chainInvoked = new AtomicBoolean(false);

        filter.doFilter(request, response,
                (servletRequest, servletResponse) -> chainInvoked.set(true));

        assertTrue(chainInvoked.get());
        assertNotNull(response.getHeader("X-Correlation-Id"));
    }

    private void assertDocumentationRequestIsAllowed(String path) throws Exception {
        MockHttpServletRequest request = request(path);
        MockHttpServletResponse response = new MockHttpServletResponse();
        AtomicBoolean chainInvoked = new AtomicBoolean(false);

        filter.doFilter(request, response,
                (servletRequest, servletResponse) -> chainInvoked.set(true));

        assertTrue(chainInvoked.get());
        assertNull(response.getHeader("X-Correlation-Id"));
        assertNull(request.getAttribute(CorrelationIdFilter.CORRELATION_ID_ATTRIBUTE));
        assertNull(MDC.get(CorrelationIdFilter.CORRELATION_ID_MDC_KEY));
    }

    private MockHttpServletRequest request(String path) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setServletPath(path);
        return request;
    }
}
