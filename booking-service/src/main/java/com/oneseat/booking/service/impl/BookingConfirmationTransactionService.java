package com.oneseat.booking.service.impl;

import com.oneseat.booking.dto.booking.BookingResponse;
import com.oneseat.booking.entity.*;
import com.oneseat.booking.exception.IdempotencyConflictException;
import com.oneseat.booking.redis.RedisSeatHoldStore;
import com.oneseat.booking.repository.BookingRepository;
import com.oneseat.booking.repository.BookingSeatRepository;
import com.oneseat.booking.repository.IdempotencyRecordRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
public class BookingConfirmationTransactionService {
    private static final String ENDPOINT = "/bookings/confirm";
    private final BookingRepository bookingRepository;
    private final BookingSeatRepository bookingSeatRepository;
    private final IdempotencyRecordRepository idempotencyRecordRepository;
    private final ObjectMapper objectMapper;
    private final long pricePerSeatCents;

    public BookingConfirmationTransactionService(
            BookingRepository bookingRepository,
            BookingSeatRepository bookingSeatRepository,
            IdempotencyRecordRepository idempotencyRecordRepository,
            ObjectMapper objectMapper,
            @Value("$" + "{oneseat.booking.price-per-seat-cents:1000}") long pricePerSeatCents) {
        if (pricePerSeatCents <= 0) throw new IllegalArgumentException("Price per seat must be greater than zero.");
        this.bookingRepository = bookingRepository;
        this.bookingSeatRepository = bookingSeatRepository;
        this.idempotencyRecordRepository = idempotencyRecordRepository;
        this.objectMapper = objectMapper;
        this.pricePerSeatCents = pricePerSeatCents;
    }

    @Transactional
    public TransactionResult createBooking(
            RedisSeatHoldStore.HoldDetails hold, String idempotencyKey, String requestHash) {
        idempotencyRecordRepository.insertIfAbsent(hold.userId(), ENDPOINT, idempotencyKey, requestHash);
        IdempotencyRecord record = idempotencyRecordRepository
                .findForUpdate(hold.userId(), ENDPOINT, idempotencyKey)
                .orElseThrow(() -> new IllegalStateException("Idempotency record was not reserved."));

        if (!record.getRequestHash().equals(requestHash)) {
            throw new IdempotencyConflictException("The Idempotency-Key was already used with a different request.");
        }
        if (record.getResponseStatus() != null && record.getResponseBody() != null) {
            return new TransactionResult(readResponse(record), record.getResponseStatus(), true);
        }
        if (record.getResponseStatus() != null || record.getResponseBody() != null) {
            throw new IllegalStateException("The stored idempotency response is incomplete.");
        }

        long amountCents = Math.multiplyExact((long) hold.seatIds().size(), pricePerSeatCents);
        UUID bookingId = UUID.randomUUID();
        Booking booking = new Booking(bookingId, hold.eventId(), hold.userId(), BookingStatus.PENDING, amountCents);
        bookingRepository.save(booking);
        bookingSeatRepository.saveAll(hold.seatIds().stream()
                .map(seatId -> new BookingSeat(new BookingSeatId(bookingId, seatId), hold.eventId()))
                .toList());

        // Check the partial unique index before persisting the successful response.
        bookingSeatRepository.flush();

        BookingResponse response = new BookingResponse(
                bookingId, hold.eventId(), hold.userId(), List.copyOf(hold.seatIds()),
                amountCents, BookingStatus.PENDING, booking.getCreatedAt());
        record.complete(201, toStoredResponse(response));
        idempotencyRecordRepository.save(record);
        idempotencyRecordRepository.flush();
        return new TransactionResult(response, 201, false);
    }

    private Map<String, Object> toStoredResponse(BookingResponse response) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("bookingId", response.bookingId().toString());
        body.put("eventId", response.eventId().toString());
        body.put("userId", response.userId());
        body.put("seatIds", response.seatIds().stream().map(UUID::toString).toList());
        body.put("amountCents", response.amountCents());
        body.put("status", response.status().name());
        body.put("createdAt", response.createdAt().toString());
        return body;
    }

    private BookingResponse readResponse(IdempotencyRecord record) {
        try {
            return objectMapper.readValue(objectMapper.writeValueAsString(record.getResponseBody()), BookingResponse.class);
        } catch (Exception exception) {
            throw new IllegalStateException("The stored idempotency response cannot be read.", exception);
        }
    }

    public record TransactionResult(BookingResponse response, int httpStatus, boolean replayed) {}
}
