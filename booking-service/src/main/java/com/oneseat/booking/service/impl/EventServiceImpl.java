package com.oneseat.booking.service.impl;

import com.oneseat.booking.service.EventService;
import com.oneseat.booking.dto.event.CreateEventRequest;
import com.oneseat.booking.dto.event.EventResponse;
import com.oneseat.booking.entity.Event;
import com.oneseat.booking.entity.Seat;
import com.oneseat.booking.repository.EventRepository;
import com.oneseat.booking.repository.SeatRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Service
public class EventServiceImpl implements EventService {
    private final EventRepository eventRepository;
    private final SeatRepository seatRepository;

    public EventServiceImpl(EventRepository eventRepository, SeatRepository seatRepository) {
        this.eventRepository = eventRepository;
        this.seatRepository = seatRepository;
    }

    @Transactional
    public EventResponse createEvent(CreateEventRequest request) {
        UUID eventId = UUID.randomUUID();
        Event event = new Event(eventId, request.name(), request.startsAt(), request.seatCount());
        Event savedEvent = eventRepository.save(event);

        List<Seat> seats = new ArrayList<>(request.seatCount());
        for (int seatNumber = 1; seatNumber <= request.seatCount(); seatNumber++) {
            seats.add(new Seat(UUID.randomUUID(), eventId, Integer.toString(seatNumber)));
        }
        seatRepository.saveAll(seats);

        return toResponse(savedEvent);
    }

    @Override
    @Transactional(readOnly = true)
    public List<EventResponse> getEvents() {
        return eventRepository.findAll().stream()
                .map(this::toResponse)
                .toList();
    }

    private EventResponse toResponse(Event event) {
        return new EventResponse(event.getId(), event.getName(),
                event.getStartsAt(), event.getSeatCount());
    }
}
