package com.oneseat.booking.controller;

import com.oneseat.booking.dto.hold.HoldResponse;
import com.oneseat.booking.exception.HoldOwnershipException;
import com.oneseat.booking.exception.ResourceNotFoundException;
import com.oneseat.booking.exception.SeatUnavailableException;
import com.oneseat.booking.service.SeatHoldService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(SeatHoldController.class)
class SeatHoldControllerWebMvcTest {

    private static final String CORRELATION_ID = "c8a7599c-1d2e-4771-86e1-e21d57dace40";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private SeatHoldService seatHoldService;

    @Test
    void shouldCreateHoldAndReturn201() throws Exception {
        UUID eventId = UUID.randomUUID();
        UUID seatId = UUID.randomUUID();
        Instant expiresAt = Instant.parse("2026-12-21T12:05:00Z");
        when(seatHoldService.createHold(eq(eventId), eq("user-one"), any()))
                .thenReturn(new HoldResponse("hold-token-123", eventId, List.of(seatId), expiresAt));

        mockMvc.perform(post("/events/{eventId}/holds", eventId)
                        .header("X-Correlation-Id", CORRELATION_ID)
                        .header("userId", "user-one")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                { "seatIds": ["%s"] }
                                """.formatted(seatId)))
                .andExpect(status().isCreated())
                .andExpect(header().string("X-Correlation-Id", CORRELATION_ID))
                .andExpect(jsonPath("$.holdToken").value("hold-token-123"))
                .andExpect(jsonPath("$.eventId").value(eventId.toString()))
                .andExpect(jsonPath("$.seatIds[0]").value(seatId.toString()))
                .andExpect(jsonPath("$.expiresAt").value(expiresAt.toString()));
    }

    @Test
    void shouldAcceptExactlyFourSeats() throws Exception {
        UUID eventId = UUID.randomUUID();
        List<UUID> seatIds = List.of(
                UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID());
        Instant expiresAt = Instant.parse("2026-12-21T12:05:00Z");
        when(seatHoldService.createHold(eq(eventId), eq("user-one"), any()))
                .thenReturn(new HoldResponse("hold-token-four-seats", eventId, seatIds, expiresAt));

        mockMvc.perform(post("/events/{eventId}/holds", eventId)
                        .header("X-Correlation-Id", CORRELATION_ID)
                        .header("userId", "user-one")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                { "seatIds": ["%s", "%s", "%s", "%s"] }
                                """.formatted(seatIds.get(0), seatIds.get(1), seatIds.get(2), seatIds.get(3))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.seatIds.length()").value(4))
                .andExpect(jsonPath("$.seatIds[0]").value(seatIds.get(0).toString()))
                .andExpect(jsonPath("$.seatIds[1]").value(seatIds.get(1).toString()))
                .andExpect(jsonPath("$.seatIds[2]").value(seatIds.get(2).toString()))
                .andExpect(jsonPath("$.seatIds[3]").value(seatIds.get(3).toString()));
    }

    @Test
    void shouldReturn409WhenAnotherUserAlreadyHoldsASeat() throws Exception {
        UUID eventId = UUID.randomUUID();
        UUID seatId = UUID.randomUUID();
        when(seatHoldService.createHold(eq(eventId), eq("user-two"), any()))
                .thenThrow(new SeatUnavailableException("One or more requested seats are already held."));

        mockMvc.perform(post("/events/{eventId}/holds", eventId)
                        .header("X-Correlation-Id", CORRELATION_ID)
                        .header("userId", "user-two")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                { "seatIds": ["%s"] }
                                """.formatted(seatId)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SEAT_UNAVAILABLE"))
                .andExpect(jsonPath("$.correlationId").value(CORRELATION_ID));
    }

    @Test
    void shouldRejectEmptySeatList() throws Exception {
        mockMvc.perform(post("/events/{eventId}/holds", UUID.randomUUID())
                        .header("X-Correlation-Id", CORRELATION_ID)
                        .header("userId", "user-one")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"seatIds\": []}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("BAD_REQUEST"));
    }

    @Test
    void shouldRejectMoreThanFourSeats() throws Exception {
        mockMvc.perform(post("/events/{eventId}/holds", UUID.randomUUID())
                        .header("X-Correlation-Id", CORRELATION_ID)
                        .header("userId", "user-one")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                { "seatIds": [
                                  "%s", "%s", "%s", "%s", "%s"
                                ] }
                                """.formatted(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(),
                                UUID.randomUUID(), UUID.randomUUID())))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("BAD_REQUEST"));
    }

    @Test
    void shouldRejectDuplicateSeatIds() throws Exception {
        UUID seatId = UUID.randomUUID();
        mockMvc.perform(post("/events/{eventId}/holds", UUID.randomUUID())
                        .header("X-Correlation-Id", CORRELATION_ID)
                        .header("userId", "user-one")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                { "seatIds": ["%s", "%s"] }
                                """.formatted(seatId, seatId)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("BAD_REQUEST"));
    }

    @Test
    void shouldRejectMissingUserIdHeader() throws Exception {
        mockMvc.perform(post("/events/{eventId}/holds", UUID.randomUUID())
                        .header("X-Correlation-Id", CORRELATION_ID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"seatIds\": [\"" + UUID.randomUUID() + "\"]}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("BAD_REQUEST"));
    }

    @Test
    void shouldReleaseHoldAndReturn204() throws Exception {
        mockMvc.perform(delete("/holds/{holdToken}", "hold-token-123")
                        .header("X-Correlation-Id", CORRELATION_ID)
                        .header("userId", "user-one"))
                .andExpect(status().isNoContent())
                .andExpect(header().string("X-Correlation-Id", CORRELATION_ID));
    }

    @Test
    void shouldReturn403WhenCallerDoesNotOwnTheHold() throws Exception {
        doThrow(new HoldOwnershipException("Only the owner can release this hold."))
                .when(seatHoldService).releaseHold("hold-token-123", "user-two");

        mockMvc.perform(delete("/holds/{holdToken}", "hold-token-123")
                        .header("X-Correlation-Id", CORRELATION_ID)
                        .header("userId", "user-two"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("HOLD_NOT_OWNED"))
                .andExpect(jsonPath("$.correlationId").value(CORRELATION_ID));
    }

    @Test
    void shouldReturn404WhenHoldDoesNotExistOrHasExpired() throws Exception {
        doThrow(new ResourceNotFoundException("Hold not found or has expired."))
                .when(seatHoldService).releaseHold("missing-token", "user-one");

        mockMvc.perform(delete("/holds/{holdToken}", "missing-token")
                        .header("X-Correlation-Id", CORRELATION_ID)
                        .header("userId", "user-one"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"));
    }

    @Test
    void shouldRejectReleaseWhenUserIdHeaderIsMissing() throws Exception {
        mockMvc.perform(delete("/holds/{holdToken}", "hold-token-123")
                        .header("X-Correlation-Id", CORRELATION_ID))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("BAD_REQUEST"));
    }


    @Test
    void shouldReturnBadRequestWhenEventIdIsNotUuid() throws Exception {
        mockMvc.perform(post("/events/{eventId}/holds", "not-a-uuid")
                        .header("X-Correlation-Id", CORRELATION_ID)
                        .header("userId", "user-one")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"seatIds\": [\"" + UUID.randomUUID() + "\"]}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("BAD_REQUEST"))
                .andExpect(jsonPath("$.correlationId").value(CORRELATION_ID));
    }

}
