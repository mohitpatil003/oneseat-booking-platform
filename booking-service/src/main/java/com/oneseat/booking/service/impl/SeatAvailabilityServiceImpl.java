package com.oneseat.booking.service.impl;

import com.oneseat.booking.service.SeatAvailabilityService;
import com.oneseat.booking.dto.event.SeatAvailabilityResponse;
import com.oneseat.booking.dto.event.SeatResponse;
import com.oneseat.booking.entity.BookingSeat;
import com.oneseat.booking.entity.BookingStatus;
import com.oneseat.booking.entity.Seat;
import com.oneseat.booking.exception.ResourceNotFoundException;
import com.oneseat.booking.repository.BookingRepository;
import com.oneseat.booking.repository.BookingSeatRepository;
import com.oneseat.booking.repository.EventRepository;
import com.oneseat.booking.repository.SeatRepository;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@Service
public class SeatAvailabilityServiceImpl implements SeatAvailabilityService {
    private final EventRepository eventRepository;
    private final SeatRepository seatRepository;
    private final BookingRepository bookingRepository;
    private final BookingSeatRepository bookingSeatRepository;
    private final StringRedisTemplate redisTemplate;

    public SeatAvailabilityServiceImpl(EventRepository eventRepository, SeatRepository seatRepository,
            BookingRepository bookingRepository, BookingSeatRepository bookingSeatRepository,
            StringRedisTemplate redisTemplate) {
        this.eventRepository = eventRepository;
        this.seatRepository = seatRepository;
        this.bookingRepository = bookingRepository;
        this.bookingSeatRepository = bookingSeatRepository;
        this.redisTemplate = redisTemplate;
    }

    public SeatAvailabilityResponse getSeatAvailability(UUID eventId) {
        if (!eventRepository.existsById(eventId)) {
            throw new ResourceNotFoundException("Event not found: " + eventId);
        }

        List<Seat> seats = seatRepository.findByEventId(eventId);
        List<BookingSeat> activeClaims =
                bookingSeatRepository.findByEventIdAndReleasedAtIsNull(eventId);

        Set<UUID> claimedSeatIds = new HashSet<>();
        Set<UUID> soldSeatIds = new HashSet<>();
        Set<UUID> confirmedBookingIds = new HashSet<>();
        bookingRepository.findByEventIdAndStatus(eventId, BookingStatus.CONFIRMED)
                .forEach(booking -> confirmedBookingIds.add(booking.getId()));

        for (BookingSeat claim : activeClaims) {
            UUID seatId = claim.getId().getSeatId();
            claimedSeatIds.add(seatId);
            if (confirmedBookingIds.contains(claim.getId().getBookingId())) {
                soldSeatIds.add(seatId);
            }
        }

        List<Seat> seatsToCheckInRedis = seats.stream()
                .filter(seat -> !claimedSeatIds.contains(seat.getId())).toList();
        Map<UUID, String> redisHolds = loadRedisHolds(eventId, seatsToCheckInRedis);

        List<SeatResponse> responses = new ArrayList<>(seats.size());
        for (Seat seat : seats) {
            SeatResponse.Status status;
            if (soldSeatIds.contains(seat.getId())) {
                status = SeatResponse.Status.SOLD;
            } else if (claimedSeatIds.contains(seat.getId()) || redisHolds.containsKey(seat.getId())) {
                // Fail closed: every active DB claim is unavailable, even if its booking state is inconsistent.
                status = SeatResponse.Status.HELD;
            } else {
                status = SeatResponse.Status.AVAILABLE;
            }
            responses.add(new SeatResponse(seat.getId(), seat.getLabel(), status));
        }
        return new SeatAvailabilityResponse(eventId, responses);
    }

    private Map<UUID, String> loadRedisHolds(UUID eventId, List<Seat> seats) {
        if (seats.isEmpty()) return Map.of();

        List<String> keys = seats.stream()
                .map(seat -> redisSeatKey(eventId, seat.getId())).toList();
        List<String> tokens = redisTemplate.opsForValue().multiGet(keys);
        if (tokens == null || tokens.size() != seats.size()) {
            throw new IllegalStateException("Redis returned an incomplete seat-hold lookup.");
        }

        Map<UUID, String> holds = new HashMap<>();
        for (int i = 0; i < seats.size(); i++) {
            if (tokens.get(i) != null) holds.put(seats.get(i).getId(), tokens.get(i));
        }
        return holds;
    }

    private String redisSeatKey(UUID eventId, UUID seatId) {
        return "oneseat:hold:{" + eventId + "}:seat:" + seatId;
    }
}
