package com.oneseat.booking.controller;

import com.oneseat.booking.dto.event.EventResponse;
import com.oneseat.booking.dto.event.SeatAvailabilityResponse;
import com.oneseat.booking.exception.ResourceNotFoundException;
import com.oneseat.booking.service.EventService;
import com.oneseat.booking.service.SeatAvailabilityService;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(EventController.class)
class EventControllerWebMvcTest {

    private static final String CORRELATION_ID = "2c5f89c0-47d2-4d52-a2a5-8e60f0c0c101";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private EventService eventService;

    @MockitoBean
    private SeatAvailabilityService seatAvailabilityService;

    @Test
    void shouldCreateEventAndReturn201() throws Exception {
        UUID eventId = UUID.randomUUID();
        Instant startsAt = Instant.parse("2027-01-10T18:00:00Z");
        when(eventService.createEvent(org.mockito.ArgumentMatchers.any()))
                .thenReturn(new EventResponse(eventId, "Concert", startsAt, 3));

        mockMvc.perform(post("/events")
                        .header("X-Correlation-Id", CORRELATION_ID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Concert",
                                  "startsAt": "2027-01-10T18:00:00Z",
                                  "seatCount": 3
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(header().string("X-Correlation-Id", CORRELATION_ID))
                .andExpect(jsonPath("$.id").value(eventId.toString()))
                .andExpect(jsonPath("$.name").value("Concert"))
                .andExpect(jsonPath("$.seatCount").value(3));
    }

    @Test
    void shouldListEvents() throws Exception {
        when(eventService.getEvents()).thenReturn(List.of(
                new EventResponse(UUID.randomUUID(), "Concert",
                        Instant.parse("2027-01-10T18:00:00Z"), 3)));

        mockMvc.perform(get("/events").header("X-Correlation-Id", CORRELATION_ID))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Correlation-Id", CORRELATION_ID))
                .andExpect(jsonPath("$[0].name").value("Concert"))
                .andExpect(jsonPath("$[0].seatCount").value(3));
    }

    @Test
    void shouldReturnEmptyArrayWhenNoEventsExist() throws Exception {
        when(eventService.getEvents()).thenReturn(List.of());

        mockMvc.perform(get("/events").header("X-Correlation-Id", CORRELATION_ID))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isArray())
                .andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void shouldRejectMissingRequiredFields() throws Exception {
        mockMvc.perform(post("/events")
                        .header("X-Correlation-Id", CORRELATION_ID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Concert"
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("BAD_REQUEST"))
                .andExpect(jsonPath("$.correlationId").value(CORRELATION_ID));
    }

    @Test
    void shouldRejectBlankEventName() throws Exception {
        mockMvc.perform(post("/events")
                        .header("X-Correlation-Id", CORRELATION_ID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "   ",
                                  "startsAt": "2027-01-10T18:00:00Z",
                                  "seatCount": 1
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("BAD_REQUEST"));
    }

    @Test
    void shouldRejectEventNameLongerThan255Characters() throws Exception {
        String eventName = "e".repeat(256);
        String requestBody = "{\"name\":\"" + eventName
                + "\",\"startsAt\":\"2027-01-10T18:00:00Z\",\"seatCount\":1}";

        mockMvc.perform(post("/events")
                        .header("X-Correlation-Id", CORRELATION_ID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(requestBody))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("BAD_REQUEST"));
    }

    @Test
    void shouldRejectSeatCountOutsideAllowedRange() throws Exception {
        mockMvc.perform(post("/events")
                        .header("X-Correlation-Id", CORRELATION_ID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Concert",
                                  "startsAt": "2027-01-10T18:00:00Z",
                                  "seatCount": 0
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("BAD_REQUEST"))
                .andExpect(jsonPath("$.correlationId").value(CORRELATION_ID));
    }

    @Test
    void shouldRejectSeatCountAboveMaximum() throws Exception {
        mockMvc.perform(post("/events")
                        .header("X-Correlation-Id", CORRELATION_ID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Concert",
                                  "startsAt": "2027-01-10T18:00:00Z",
                                  "seatCount": 10001
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("BAD_REQUEST"));
    }

    @Test
    void shouldRejectMalformedJson() throws Exception {
        mockMvc.perform(post("/events")
                        .header("X-Correlation-Id", CORRELATION_ID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{invalid-json"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("BAD_REQUEST"))
                .andExpect(jsonPath("$.correlationId").value(CORRELATION_ID));
    }

    @Test
    void shouldReturnSeatAvailability() throws Exception {
        UUID eventId = UUID.randomUUID();
        when(seatAvailabilityService.getSeatAvailability(eventId))
                .thenReturn(new SeatAvailabilityResponse(eventId, List.of()));

        mockMvc.perform(get("/events/{eventId}/seats", eventId)
                        .header("X-Correlation-Id", CORRELATION_ID))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.eventId").value(eventId.toString()))
                .andExpect(jsonPath("$.seats").isArray());
    }

    @Test
    void shouldReturnConsistentNotFoundError() throws Exception {
        UUID eventId = UUID.randomUUID();
        when(seatAvailabilityService.getSeatAvailability(eventId))
                .thenThrow(new ResourceNotFoundException("Event not found."));

        mockMvc.perform(get("/events/{eventId}/seats", eventId)
                        .header("X-Correlation-Id", CORRELATION_ID))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"))
                .andExpect(jsonPath("$.message").value("Event not found."))
                .andExpect(jsonPath("$.correlationId").value(CORRELATION_ID));
    }

    @Test
    void shouldReturnDependencyUnavailableErrorWhenDatabaseIsUnavailable() throws Exception {
        when(eventService.getEvents())
                .thenThrow(new DataAccessResourceFailureException("Database unavailable"));

        mockMvc.perform(get("/events").header("X-Correlation-Id", CORRELATION_ID))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("DEPENDENCY_UNAVAILABLE"))
                .andExpect(jsonPath("$.message").value("A required data service is temporarily unavailable."))
                .andExpect(jsonPath("$.correlationId").value(CORRELATION_ID));
    }

    @Test
    void shouldReturnInternalErrorForUnexpectedException() throws Exception {
        when(eventService.getEvents()).thenThrow(new IllegalStateException("Unexpected failure"));

        mockMvc.perform(get("/events").header("X-Correlation-Id", CORRELATION_ID))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.code").value("INTERNAL_ERROR"))
                .andExpect(jsonPath("$.correlationId").value(CORRELATION_ID));
    }

    @Test
    void shouldGenerateCorrelationIdWhenHeaderIsMissing() throws Exception {
        when(eventService.getEvents()).thenReturn(List.of());

        mockMvc.perform(get("/events"))
                .andExpect(status().isOk())
                .andExpect(result -> UUID.fromString(
                        result.getResponse().getHeader("X-Correlation-Id")));
    }

    @Test
    void shouldRejectMultipleCorrelationIdHeaders() throws Exception {
        mockMvc.perform(get("/events")
                        .header("X-Correlation-Id", CORRELATION_ID, UUID.randomUUID().toString()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_CORRELATION_ID"))
                .andExpect(header().exists("X-Correlation-Id"));
    }

    @Test
    void shouldRejectInvalidCorrelationIdWithConsistentErrorJson() throws Exception {
        mockMvc.perform(get("/events").header("X-Correlation-Id", "not-a-uuid"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_CORRELATION_ID"))
                .andExpect(jsonPath("$.correlationId").isNotEmpty())
                .andExpect(header().exists("X-Correlation-Id"));
    }

    @Test
    void shouldReturnBadRequestWhenEventIdIsNotUuid() throws Exception {
        mockMvc.perform(get("/events/{eventId}/seats", "not-a-uuid")
                        .header("X-Correlation-Id", CORRELATION_ID))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("BAD_REQUEST"))
                .andExpect(jsonPath("$.correlationId").value(CORRELATION_ID));
    }

}
