package com.oneseat.booking.service;

import com.oneseat.booking.dto.event.CreateEventRequest;
import com.oneseat.booking.dto.event.EventResponse;
import com.oneseat.booking.entity.Event;
import com.oneseat.booking.entity.Seat;
import com.oneseat.booking.repository.EventRepository;
import com.oneseat.booking.repository.SeatRepository;
import com.oneseat.booking.service.impl.EventServiceImpl;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class EventServiceTest {
    @Mock private EventRepository eventRepository;
    @Mock private SeatRepository seatRepository;
    @InjectMocks private EventServiceImpl eventService;

    @Test
    void shouldCreateEventAndGenerateRequestedNumberOfSeats() {
        Instant startsAt = Instant.parse("2027-01-10T18:00:00Z");
        CreateEventRequest request = new CreateEventRequest("Concert", startsAt, 3);
        when(eventRepository.save(any(Event.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(seatRepository.saveAll(anyList())).thenAnswer(invocation -> invocation.getArgument(0));

        EventResponse response = eventService.createEvent(request);
        assertEquals("Concert", response.name());
        assertEquals(startsAt, response.startsAt());
        assertEquals(3, response.seatCount());

        ArgumentCaptor<Iterable<Seat>> captor = ArgumentCaptor.forClass(Iterable.class);
        verify(seatRepository).saveAll(captor.capture());
        List<Seat> savedSeats = new ArrayList<>();
        captor.getValue().forEach(savedSeats::add);
        assertEquals(3, savedSeats.size());
        assertEquals(List.of("1", "2", "3"), savedSeats.stream().map(Seat::getLabel).toList());
        assertEquals(java.util.Collections.nCopies(3, response.id()),
                savedSeats.stream().map(Seat::getEventId).toList());
    }

    @Test
    void shouldReturnAllEventsAsResponseDtos() {
        Event first = new Event(UUID.randomUUID(), "Concert",
                Instant.parse("2027-01-10T18:00:00Z"), 3);
        Event second = new Event(UUID.randomUUID(), "Theatre",
                Instant.parse("2027-02-10T18:00:00Z"), 5);
        when(eventRepository.findAll()).thenReturn(List.of(first, second));

        List<EventResponse> responses = eventService.getEvents();

        assertEquals(2, responses.size());
        assertEquals("Concert", responses.get(0).name());
        assertEquals("Theatre", responses.get(1).name());
        verify(eventRepository).findAll();
    }

    @Test
    void shouldReturnEmptyListWhenNoEventsExist() {
        when(eventRepository.findAll()).thenReturn(List.of());

        assertEquals(List.of(), eventService.getEvents());
        verify(eventRepository).findAll();
    }
}
