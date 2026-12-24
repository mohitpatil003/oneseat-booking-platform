package com.oneseat.booking.controller;

import com.oneseat.booking.dto.booking.BookingResponse;
import com.oneseat.booking.dto.booking.ConfirmBookingRequest;
import com.oneseat.booking.entity.BookingStatus;
import com.oneseat.booking.exception.BookingOwnershipException;
import com.oneseat.booking.exception.IdempotencyConflictException;
import com.oneseat.booking.exception.ResourceNotFoundException;
import com.oneseat.booking.service.BookingConfirmationService;
import com.oneseat.booking.service.BookingQueryService;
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
import java.sql.SQLException;

import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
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

    @MockitoBean
    private BookingQueryService bookingQueryService;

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
    void shouldMapActiveSeatConstraintViolationTo409() throws Exception {
        when(bookingConfirmationService.confirm(
                eq("user-one"), eq("idem-constraint"), eq(new ConfirmBookingRequest("event.token"))))
                .thenThrow(new DataIntegrityViolationException("duplicate active seat claim",
                        new org.hibernate.exception.ConstraintViolationException(
                                "duplicate active seat claim", new SQLException("duplicate key"),
                                "uq_booking_seats_active_seat")));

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
    void shouldNotMapUnrelatedDatabaseConstraintViolationToSeatConflict() throws Exception {
        when(bookingConfirmationService.confirm(
                eq("user-one"), eq("idem-other-constraint"), eq(new ConfirmBookingRequest("event.token"))))
                .thenThrow(new DataIntegrityViolationException("unrelated constraint violation",
                        new org.hibernate.exception.ConstraintViolationException(
                                "unrelated constraint violation", new SQLException("duplicate key"),
                                "uq_events_name")));

        mockMvc.perform(post("/bookings/confirm")
                        .header("X-Correlation-Id", CORRELATION_ID)
                        .header("userId", "user-one")
                        .header("Idempotency-Key", "idem-other-constraint")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"holdToken\":\"event.token\"}"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.code").value("INTERNAL_ERROR"))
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
    @Test
    void shouldRetrieveBookingForItsOwner() throws Exception {
        UUID bookingId = UUID.randomUUID();
        UUID eventId = UUID.randomUUID();
        UUID seatId = UUID.randomUUID();
        BookingResponse response = new BookingResponse(
                bookingId, eventId, "user-one", List.of(seatId), 1_000L,
                BookingStatus.PENDING, Instant.parse("2026-12-22T10:00:00Z"));
        when(bookingQueryService.getBooking("user-one", bookingId)).thenReturn(response);

        mockMvc.perform(get("/bookings/{bookingId}", bookingId)
                        .header("X-Correlation-Id", CORRELATION_ID)
                        .header("userId", "user-one"))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Correlation-Id", CORRELATION_ID))
                .andExpect(jsonPath("$.bookingId").value(bookingId.toString()))
                .andExpect(jsonPath("$.eventId").value(eventId.toString()))
                .andExpect(jsonPath("$.seatIds[0]").value(seatId.toString()))
                .andExpect(jsonPath("$.status").value("PENDING"));
    }

    @Test
    void shouldReturn403WhenAnotherUserRequestsBooking() throws Exception {
        UUID bookingId = UUID.randomUUID();
        when(bookingQueryService.getBooking("user-two", bookingId))
                .thenThrow(new BookingOwnershipException("The caller does not own this booking."));

        mockMvc.perform(get("/bookings/{bookingId}", bookingId)
                        .header("X-Correlation-Id", CORRELATION_ID)
                        .header("userId", "user-two"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("BOOKING_NOT_OWNED"))
                .andExpect(jsonPath("$.correlationId").value(CORRELATION_ID));
    }

    @Test
    void shouldReturn404WhenBookingDoesNotExist() throws Exception {
        UUID bookingId = UUID.randomUUID();
        when(bookingQueryService.getBooking("user-one", bookingId))
                .thenThrow(new ResourceNotFoundException("Booking was not found."));

        mockMvc.perform(get("/bookings/{bookingId}", bookingId)
                        .header("X-Correlation-Id", CORRELATION_ID)
                        .header("userId", "user-one"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"));
    }

    @Test
    void shouldReturn400WhenUserIdHeaderIsMissing() throws Exception {
        mockMvc.perform(get("/bookings/{bookingId}", UUID.randomUUID())
                        .header("X-Correlation-Id", CORRELATION_ID))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("BAD_REQUEST"));
    }


    @Test
    void shouldReturnBadRequestWhenBookingIdIsNotUuid() throws Exception {
        mockMvc.perform(get("/bookings/{bookingId}", "not-a-uuid")
                        .header("X-Correlation-Id", CORRELATION_ID)
                        .header("userId", "user-one"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("BAD_REQUEST"))
                .andExpect(jsonPath("$.correlationId").value(CORRELATION_ID));
    }

}
