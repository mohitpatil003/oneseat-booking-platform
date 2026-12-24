package com.oneseat.booking.service;

import com.oneseat.booking.PostgresRedisIntegrationTest;
import com.oneseat.booking.dto.booking.BookingResponse;
import com.oneseat.booking.dto.booking.ConfirmBookingRequest;
import com.oneseat.booking.dto.event.CreateEventRequest;
import com.oneseat.booking.dto.event.EventResponse;
import com.oneseat.booking.dto.event.SeatAvailabilityResponse;
import com.oneseat.booking.dto.hold.CreateHoldRequest;
import com.oneseat.booking.dto.hold.HoldResponse;
import com.oneseat.booking.entity.BookingStatus;
import com.oneseat.booking.repository.BookingRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.ObjectMapper;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@AutoConfigureMockMvc
class BookingApiIntegrationTest extends PostgresRedisIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private BookingRepository bookingRepository;

    @Test
    void shouldRejectBookingRetrievalWhenHeaderIdentifiesAnotherUser() throws Exception {
        String owner = "booking-owner-" + UUID.randomUUID();
        TestHold hold = createHold(owner);
        BookingResponse booking = confirm(hold, owner, "owner-read-" + UUID.randomUUID());

        mockMvc.perform(get("/bookings/{bookingId}", booking.bookingId())
                        .header("userId", "different-user-" + UUID.randomUUID()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("BOOKING_NOT_OWNED"));

        mockMvc.perform(get("/bookings/{bookingId}", booking.bookingId())
                        .header("userId", owner))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.bookingId").value(booking.bookingId().toString()));
    }

    @Test
    void shouldReplayDelayedConfirmationWithSameBookingIdAndNeverCreateSecondBooking() throws Exception {
        String userId = "retry-owner-" + UUID.randomUUID();
        TestHold hold = createHold(userId);
        String idempotencyKey = "delayed-retry-" + UUID.randomUUID();
        String requestBody = objectMapper.writeValueAsString(new ConfirmBookingRequest(hold.holdToken()));

        MvcResult firstResult = mockMvc.perform(post("/bookings/confirm")
                        .header("userId", userId)
                        .header("Idempotency-Key", idempotencyKey)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(requestBody))
                .andExpect(status().isCreated())
                .andReturn();
        BookingResponse first = objectMapper.readValue(
                firstResult.getResponse().getContentAsString(), BookingResponse.class);

        Thread.sleep(1_100L);

        MvcResult replayResult = mockMvc.perform(post("/bookings/confirm")
                        .header("userId", userId)
                        .header("Idempotency-Key", idempotencyKey)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(requestBody))
                .andExpect(status().isCreated())
                .andReturn();
        BookingResponse replay = objectMapper.readValue(
                replayResult.getResponse().getContentAsString(), BookingResponse.class);

        assertThat(replay.bookingId()).isEqualTo(first.bookingId());
        assertThat(replay).isEqualTo(first);
        assertThat(bookingRepository.findByEventIdAndStatus(hold.eventId(), BookingStatus.PENDING))
                .hasSize(1);

        mockMvc.perform(post("/bookings/confirm")
                        .header("userId", userId)
                        .header("Idempotency-Key", idempotencyKey + "-new-operation")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(requestBody))
                .andExpect(status().isNotFound());

        assertThat(bookingRepository.findByEventIdAndStatus(hold.eventId(), BookingStatus.PENDING))
                .hasSize(1);
    }

    @Test
    void shouldNormalizeIdentityAndIdempotencyKeyAcrossHoldConfirmAndBookingRead() throws Exception {
        String userId = "normalized-owner-" + UUID.randomUUID();
        TestHold hold = createHold("  " + userId + "  ");
        String requestBody = objectMapper.writeValueAsString(new ConfirmBookingRequest(hold.holdToken()));
        String keyWithWhitespace = "  normalized-key-" + UUID.randomUUID() + "  ";
        String normalizedKey = keyWithWhitespace.strip();

        MvcResult firstResult = mockMvc.perform(post("/bookings/confirm")
                        .header("userId", userId)
                        .header("Idempotency-Key", keyWithWhitespace)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(requestBody))
                .andExpect(status().isCreated())
                .andReturn();
        BookingResponse first = objectMapper.readValue(
                firstResult.getResponse().getContentAsString(), BookingResponse.class);

        MvcResult replayResult = mockMvc.perform(post("/bookings/confirm")
                        .header("userId", "  " + userId + "  ")
                        .header("Idempotency-Key", normalizedKey)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(requestBody))
                .andExpect(status().isCreated())
                .andReturn();
        BookingResponse replay = objectMapper.readValue(
                replayResult.getResponse().getContentAsString(), BookingResponse.class);

        assertThat(replay.bookingId()).isEqualTo(first.bookingId());

        mockMvc.perform(get("/bookings/{bookingId}", first.bookingId())
                        .header("userId", "  " + userId + "  "))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.userId").value(userId));

        assertThat(bookingRepository.findByEventIdAndStatus(hold.eventId(), BookingStatus.PENDING))
                .hasSize(1);
    }

    @Test
    void shouldRejectUserIdsLongerThanTheDatabaseColumnLimit() throws Exception {
        String userId = "u".repeat(256);

        mockMvc.perform(post("/events/{eventId}/holds", UUID.randomUUID())
                        .header("userId", userId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"seatIds\":[\"" + UUID.randomUUID() + "\"]}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("BAD_REQUEST"));

        mockMvc.perform(post("/bookings/confirm")
                        .header("userId", userId)
                        .header("Idempotency-Key", "long-user-id")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"holdToken\":\"event.token\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("BAD_REQUEST"));

        mockMvc.perform(get("/bookings/{bookingId}", UUID.randomUUID())
                        .header("userId", userId))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("BAD_REQUEST"));
    }

    private BookingResponse confirm(TestHold hold, String userId, String idempotencyKey) throws Exception {
        MvcResult result = mockMvc.perform(post("/bookings/confirm")
                        .header("userId", userId)
                        .header("Idempotency-Key", idempotencyKey)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new ConfirmBookingRequest(hold.holdToken()))))
                .andExpect(status().isCreated())
                .andReturn();
        return objectMapper.readValue(result.getResponse().getContentAsString(), BookingResponse.class);
    }

    private TestHold createHold(String userId) throws Exception {
        String eventBody = objectMapper.writeValueAsString(
                new CreateEventRequest("API integration test event",
                        Instant.now().plusSeconds(3_600), 2));
        MvcResult eventResult = mockMvc.perform(post("/events")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(eventBody))
                .andExpect(status().isCreated())
                .andReturn();
        EventResponse event = objectMapper.readValue(
                eventResult.getResponse().getContentAsString(), EventResponse.class);

        MvcResult availabilityResult = mockMvc.perform(
                        get("/events/{eventId}/seats", event.id()))
                .andExpect(status().isOk())
                .andReturn();
        SeatAvailabilityResponse availability = objectMapper.readValue(
                availabilityResult.getResponse().getContentAsString(), SeatAvailabilityResponse.class);
        List<UUID> seatIds = availability.seats().stream()
                .map(seat -> seat.seatId())
                .limit(1)
                .toList();

        MvcResult holdResult = mockMvc.perform(post("/events/{eventId}/holds", event.id())
                        .header("userId", userId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new CreateHoldRequest(seatIds))))
                .andExpect(status().isCreated())
                .andReturn();
        HoldResponse hold = objectMapper.readValue(
                holdResult.getResponse().getContentAsString(), HoldResponse.class);
        return new TestHold(event.id(), hold.holdToken());
    }

    private record TestHold(UUID eventId, String holdToken) {
    }
}
