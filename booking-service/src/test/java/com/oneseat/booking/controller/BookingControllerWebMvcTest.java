package com.oneseat.booking.controller;

import com.oneseat.booking.dto.booking.BookingResponse;
import com.oneseat.booking.dto.booking.ConfirmBookingRequest;
import com.oneseat.booking.entity.BookingStatus;
import com.oneseat.booking.exception.IdempotencyConflictException;
import com.oneseat.booking.service.BookingConfirmationService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(BookingController.class)
class BookingControllerWebMvcTest {

    private static final String CORRELATION_ID = "c8a7599c-1d2e-4771-86e1-e21d57dace40";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private BookingConfirmationService bookingConfirmationService;

    @Test
    void shouldConfirmBookingAndReturn201() throws Exception {
        UUID bookingId = UUID.randomUUID();
        UUID eventId = UUID.randomUUID();
        UUID seatId = UUID.randomUUID();
        BookingResponse response = new BookingResponse(
                bookingId, eventId, "user-one", List.of(seatId), 1_000L,
                BookingStatus.PENDING, Instant.parse("2026-12-21T12:00:00Z"));
        when(bookingConfirmationService.confirm(
                eq("user-one"), eq("idem-123"), eq(new ConfirmBookingRequest("event.token"))))
                .thenReturn(new BookingConfirmationService.ConfirmationResult(201, response));

        mockMvc.perform(post("/bookings/confirm")
                        .header("X-Correlation-Id", CORRELATION_ID)
                        .header("userId", "user-one")
                        .header("Idempotency-Key", "idem-123")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"holdToken":"event.token"}
                                """))
                .andExpect(status().isCreated())
                .andExpect(header().string("X-Correlation-Id", CORRELATION_ID))
                .andExpect(jsonPath("$.bookingId").value(bookingId.toString()))
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(jsonPath("$.amountCents").value(1_000));
    }

    @Test
    void shouldReturn400WhenIdempotencyKeyIsMissing() throws Exception {
        mockMvc.perform(post("/bookings/confirm")
                        .header("X-Correlation-Id", CORRELATION_ID)
                        .header("userId", "user-one")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"holdToken\":\"event.token\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("BAD_REQUEST"));
    }

    @Test
    void shouldMapDatabaseConstraintViolationTo409() throws Exception {
        when(bookingConfirmationService.confirm(
                eq("user-one"), eq("idem-constraint"), eq(new ConfirmBookingRequest("event.token"))))
                .thenThrow(new DataIntegrityViolationException("duplicate active seat claim"));

        mockMvc.perform(post("/bookings/confirm")
                        .header("X-Correlation-Id", CORRELATION_ID)
                        .header("userId", "user-one")
                        .header("Idempotency-Key", "idem-constraint")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"holdToken":"event.token"}
                                """))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SEAT_UNAVAILABLE"))
                .andExpect(jsonPath("$.correlationId").value(CORRELATION_ID));
    }

    @Test
    void shouldReturn409WhenIdempotencyKeyIsReusedWithDifferentRequest() throws Exception {
        when(bookingConfirmationService.confirm(
                eq("user-one"), eq("idem-123"), eq(new ConfirmBookingRequest("different.token"))))
                .thenThrow(new IdempotencyConflictException(
                        "The Idempotency-Key was already used with a different request."));

        mockMvc.perform(post("/bookings/confirm")
                        .header("X-Correlation-Id", CORRELATION_ID)
                        .header("userId", "user-one")
                        .header("Idempotency-Key", "idem-123")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"holdToken\":\"different.token\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("IDEMPOTENCY_CONFLICT"))
                .andExpect(jsonPath("$.correlationId").value(CORRELATION_ID));
    }
}
