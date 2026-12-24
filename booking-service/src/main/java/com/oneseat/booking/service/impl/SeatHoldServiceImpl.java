package com.oneseat.booking.service.impl;

import com.oneseat.booking.dto.hold.CreateHoldRequest;
import com.oneseat.booking.dto.hold.HoldResponse;
import com.oneseat.booking.entity.BookingSeat;
import com.oneseat.booking.entity.Seat;
import com.oneseat.booking.exception.HoldOwnershipException;
import com.oneseat.booking.exception.InvalidHoldRequestException;
import com.oneseat.booking.exception.ResourceNotFoundException;
import com.oneseat.booking.exception.SeatUnavailableException;
import com.oneseat.booking.redis.RedisSeatHoldStore;
import com.oneseat.booking.repository.BookingSeatRepository;
import com.oneseat.booking.repository.EventRepository;
import com.oneseat.booking.repository.SeatRepository;
import com.oneseat.booking.service.SeatHoldService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import tools.jackson.databind.ObjectMapper;

import java.time.Duration;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

@Service
public class SeatHoldServiceImpl implements SeatHoldService {

    private final EventRepository eventRepository;
    private final SeatRepository seatRepository;
    private final BookingSeatRepository bookingSeatRepository;
    private final RedisSeatHoldStore redisSeatHoldStore;
    private final ObjectMapper objectMapper;
    private final Duration holdTtl;

    public SeatHoldServiceImpl(
            EventRepository eventRepository,
            SeatRepository seatRepository,
            BookingSeatRepository bookingSeatRepository,
            RedisSeatHoldStore redisSeatHoldStore,
            ObjectMapper objectMapper,
            @Value("${oneseat.holds.ttl:5m}") Duration holdTtl) {
        this.eventRepository = eventRepository;
        this.seatRepository = seatRepository;
        this.bookingSeatRepository = bookingSeatRepository;
        this.redisSeatHoldStore = redisSeatHoldStore;
        this.objectMapper = objectMapper;
        if (holdTtl == null || holdTtl.isZero() || holdTtl.isNegative() || holdTtl.toMillis() < 1) {
            throw new IllegalArgumentException("Hold TTL must be at least one millisecond.");
        }
        this.holdTtl = holdTtl;
    }

    @Override
    public HoldResponse createHold(UUID eventId, String userId, CreateHoldRequest request) {
        String normalizedUserId = normalizeUserId(userId);
        if (request == null || request.seatIds() == null
                || request.seatIds().isEmpty() || request.seatIds().size() > 4) {
            throw new InvalidHoldRequestException("A hold must contain between one and four seats.");
        }

        if (request.seatIds().stream().anyMatch(Objects::isNull)) {
            throw new InvalidHoldRequestException("Seat IDs must not contain null values.");
        }
        List<UUID> requestedSeatIds = List.copyOf(request.seatIds());
        Set<UUID> uniqueSeatIds = new HashSet<>(requestedSeatIds);
        if (uniqueSeatIds.size() != requestedSeatIds.size()) {
            throw new InvalidHoldRequestException("Seat IDs must be unique.");
        }

        if (!eventRepository.existsById(eventId)) {
            throw new ResourceNotFoundException("Event not found: " + eventId);
        }

        List<Seat> eventSeats = seatRepository.findByEventIdAndIdIn(eventId, requestedSeatIds);
        if (eventSeats.size() != requestedSeatIds.size()) {
            throw new ResourceNotFoundException("One or more requested seats were not found for this event.");
        }

        Set<UUID> requestedIds = Set.copyOf(requestedSeatIds);
        boolean hasActiveBookingClaim = bookingSeatRepository
                .findByEventIdAndReleasedAtIsNull(eventId)
                .stream()
                .map(BookingSeat::getId)
                .map(id -> id.getSeatId())
                .anyMatch(requestedIds::contains);
        if (hasActiveBookingClaim) {
            throw new SeatUnavailableException("One or more requested seats are already reserved by a booking.");
        }

        // The client treats this as opaque. The event prefix identifies the
        // Redis Cluster hash slot when the release endpoint receives only the token.
        String holdToken = eventId + "." + UUID.randomUUID();
        Instant expiresAt = Instant.now().plus(holdTtl);
        String metadataJson = objectMapper.writeValueAsString(Map.of(
                "holdToken", holdToken,
                "eventId", eventId.toString(),
                "userId", normalizedUserId,
                "seatIds", requestedSeatIds.stream().map(UUID::toString).toList(),
                "expiresAt", expiresAt.toString()));

        boolean acquired = redisSeatHoldStore.tryHoldSeats(
                eventId, requestedSeatIds, holdToken, metadataJson, holdTtl);
        if (!acquired) {
            throw new SeatUnavailableException("One or more requested seats are already held.");
        }

        return new HoldResponse(holdToken, eventId, requestedSeatIds, expiresAt);
    }

    @Override
    public void releaseHold(String holdToken, String userId) {
        String normalizedUserId = normalizeUserId(userId);

        RedisSeatHoldStore.ReleaseResult result =
                redisSeatHoldStore.releaseHold(holdToken, normalizedUserId);
        switch (result) {
            case RELEASED -> {
                // The controller returns HTTP 204 after this method completes.
            }
            case NOT_FOUND -> throw new ResourceNotFoundException("Hold not found or has expired.");
            case NOT_OWNER -> throw new HoldOwnershipException("Only the owner of a hold can release it.");
        }
    }

    private String normalizeUserId(String userId) {
        if (userId == null || userId.isBlank()) {
            throw new InvalidHoldRequestException("userId must not be blank.");
        }
        String normalized = userId.strip();
        if (normalized.length() > 255) {
            throw new InvalidHoldRequestException("userId must not exceed 255 characters.");
        }
        return normalized;
    }

}
