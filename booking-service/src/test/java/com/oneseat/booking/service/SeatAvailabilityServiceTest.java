package com.oneseat.booking.service;

import com.oneseat.booking.dto.event.SeatAvailabilityResponse;
import com.oneseat.booking.dto.event.SeatResponse;
import com.oneseat.booking.entity.Booking;
import com.oneseat.booking.entity.BookingSeat;
import com.oneseat.booking.entity.BookingSeatId;
import com.oneseat.booking.entity.BookingStatus;
import com.oneseat.booking.entity.Seat;
import com.oneseat.booking.exception.ResourceNotFoundException;
import com.oneseat.booking.repository.BookingRepository;
import com.oneseat.booking.repository.BookingSeatRepository;
import com.oneseat.booking.repository.EventRepository;
import com.oneseat.booking.repository.SeatRepository;
import com.oneseat.booking.service.impl.SeatAvailabilityServiceImpl;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SeatAvailabilityServiceTest {
    @Mock private EventRepository eventRepository;
    @Mock private SeatRepository seatRepository;
    @Mock private BookingRepository bookingRepository;
    @Mock private BookingSeatRepository bookingSeatRepository;
    @Mock private StringRedisTemplate redisTemplate;

    @Test
    void shouldDeriveAvailableHeldAndSoldStatusesFromDatabaseAndRedis() {
        UUID eventId = UUID.randomUUID();
        UUID confirmedId = UUID.randomUUID();
        UUID pendingId = UUID.randomUUID();
        Seat sold = new Seat(UUID.randomUUID(), eventId, "1");
        Seat pending = new Seat(UUID.randomUUID(), eventId, "2");
        Seat redisHeld = new Seat(UUID.randomUUID(), eventId, "3");
        Seat available = new Seat(UUID.randomUUID(), eventId, "4");
        Booking confirmed = new Booking(confirmedId, eventId, UUID.randomUUID(), BookingStatus.CONFIRMED, 100L);

        when(eventRepository.existsById(eventId)).thenReturn(true);
        when(seatRepository.findByEventId(eventId)).thenReturn(List.of(sold, pending, redisHeld, available));
        when(bookingRepository.findByEventIdAndStatus(eventId, BookingStatus.CONFIRMED))
                .thenReturn(List.of(confirmed));
        when(bookingSeatRepository.findByEventIdAndReleasedAtIsNull(eventId)).thenReturn(List.of(
                new BookingSeat(new BookingSeatId(confirmedId, sold.getId()), eventId),
                new BookingSeat(new BookingSeatId(pendingId, pending.getId()), eventId)));

        @SuppressWarnings("unchecked")
        ValueOperations<String, String> operations = mock(ValueOperations.class);
        when(redisTemplate.opsForValue()).thenReturn(operations);
        String redisKey = "oneseat:hold:{" + eventId + "}:seat:" + redisHeld.getId();
        String availableKey = "oneseat:hold:{" + eventId + "}:seat:" + available.getId();
        when(operations.multiGet(List.of(redisKey, availableKey))).thenReturn(Arrays.asList("token", null));

        SeatAvailabilityServiceImpl service = new SeatAvailabilityServiceImpl(eventRepository, seatRepository,
                bookingRepository, bookingSeatRepository, redisTemplate);
        SeatAvailabilityResponse result = service.getSeatAvailability(eventId);
        assertEquals(eventId, result.eventId());
        assertEquals(List.of(SeatResponse.Status.SOLD, SeatResponse.Status.HELD,
                SeatResponse.Status.HELD, SeatResponse.Status.AVAILABLE),
                result.seats().stream().map(SeatResponse::status).toList());
        verify(operations).multiGet(List.of(redisKey, availableKey));
    }

    @Test
    void shouldRejectAvailabilityRequestForUnknownEvent() {
        UUID eventId = UUID.randomUUID();
        when(eventRepository.existsById(eventId)).thenReturn(false);
        SeatAvailabilityServiceImpl service = new SeatAvailabilityServiceImpl(eventRepository, seatRepository,
                bookingRepository, bookingSeatRepository, redisTemplate);
        assertThrows(ResourceNotFoundException.class, () -> service.getSeatAvailability(eventId));
    }
}
