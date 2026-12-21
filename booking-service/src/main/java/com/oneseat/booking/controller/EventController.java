package com.oneseat.booking.controller;

import com.oneseat.booking.dto.event.CreateEventRequest;
import com.oneseat.booking.dto.event.EventResponse;
import com.oneseat.booking.dto.event.SeatAvailabilityResponse;
import com.oneseat.booking.service.EventService;
import com.oneseat.booking.service.SeatAvailabilityService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
public class EventController {
    private final EventService eventService;
    private final SeatAvailabilityService seatAvailabilityService;

    public EventController(EventService eventService, SeatAvailabilityService seatAvailabilityService) {
        this.eventService = eventService;
        this.seatAvailabilityService = seatAvailabilityService;
    }

    @PostMapping("/events")
    public ResponseEntity<EventResponse> createEvent(@Valid @RequestBody CreateEventRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(eventService.createEvent(request));
    }

    @GetMapping("/events")
    public ResponseEntity<List<EventResponse>> getEvents() {
        return ResponseEntity.ok(eventService.getEvents());
    }

    @GetMapping("/events/{eventId}/seats")
    public ResponseEntity<SeatAvailabilityResponse> getSeatAvailability(@PathVariable UUID eventId) {
        return ResponseEntity.ok(seatAvailabilityService.getSeatAvailability(eventId));
    }
}
