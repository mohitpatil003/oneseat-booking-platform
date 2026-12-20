package com.oneseat.booking.controller;

import com.oneseat.booking.dto.event.CreateEventRequest;
import com.oneseat.booking.dto.event.EventResponse;
import com.oneseat.booking.dto.event.SeatAvailabilityResponse;
import com.oneseat.booking.service.EventService;
import com.oneseat.booking.service.SeatAvailabilityService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class EventControllerTest {
    private EventService eventService;
    private SeatAvailabilityService availabilityService;
    private EventController controller;

    @BeforeEach
    void setUp() {
        eventService = mock(EventService.class);
        availabilityService = mock(SeatAvailabilityService.class);
        controller = new EventController(eventService, availabilityService);
    }

    @Test
    void shouldReturnCreatedWhenEventIsCreated() {
        CreateEventRequest request = new CreateEventRequest("Concert",
                Instant.parse("2027-01-10T18:00:00Z"), 3);
        EventResponse expected = new EventResponse(UUID.randomUUID(), "Concert", request.startsAt(), 3);
        when(eventService.createEvent(request)).thenReturn(expected);
        var response = controller.createEvent(request);
        assertEquals(201, response.getStatusCode().value());
        assertEquals(expected, response.getBody());
        verify(eventService).createEvent(request);
    }

    @Test
    void shouldReturnSeatAvailabilityForEvent() {
        UUID eventId = UUID.randomUUID();
        SeatAvailabilityResponse expected = new SeatAvailabilityResponse(eventId, List.of());
        when(availabilityService.getSeatAvailability(eventId)).thenReturn(expected);
        var response = controller.getSeatAvailability(eventId);
        assertEquals(200, response.getStatusCode().value());
        assertEquals(expected, response.getBody());
        verify(availabilityService).getSeatAvailability(eventId);
    }
}
