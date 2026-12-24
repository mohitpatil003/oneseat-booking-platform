package com.oneseat.booking.service.impl;

import com.oneseat.booking.dto.booking.BookingResponse;
import com.oneseat.booking.dto.booking.ConfirmBookingRequest;
import com.oneseat.booking.entity.IdempotencyRecord;
import com.oneseat.booking.entity.IdempotencyRecordId;
import com.oneseat.booking.exception.IdempotencyConflictException;
import com.oneseat.booking.exception.InvalidHoldRequestException;
import com.oneseat.booking.redis.RedisSeatHoldStore;
import com.oneseat.booking.repository.IdempotencyRecordRepository;
import com.oneseat.booking.service.BookingConfirmationService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import tools.jackson.databind.ObjectMapper;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

@Service
public class BookingConfirmationServiceImpl implements BookingConfirmationService {
    private static final Logger log = LoggerFactory.getLogger(BookingConfirmationServiceImpl.class);
    private static final String ENDPOINT = "/bookings/confirm";
    private final RedisSeatHoldStore redisSeatHoldStore;
    private final IdempotencyRecordRepository idempotencyRecordRepository;
    private final BookingConfirmationTransactionService transactionService;
    private final ObjectMapper objectMapper;

    public BookingConfirmationServiceImpl(
            RedisSeatHoldStore redisSeatHoldStore,
            IdempotencyRecordRepository idempotencyRecordRepository,
            BookingConfirmationTransactionService transactionService,
            ObjectMapper objectMapper) {
        this.redisSeatHoldStore = redisSeatHoldStore;
        this.idempotencyRecordRepository = idempotencyRecordRepository;
        this.transactionService = transactionService;
        this.objectMapper = objectMapper;
    }

    @Override
    public ConfirmationResult confirm(String userId, String idempotencyKey, ConfirmBookingRequest request) {
        String normalizedUserId = normalizeUserId(userId);
        String normalizedIdempotencyKey = normalizeIdempotencyKey(idempotencyKey);
        if (request == null || request.holdToken() == null || request.holdToken().isBlank()) {
            throw new InvalidHoldRequestException("holdToken must not be blank.");
        }

        String requestHash = hashRequest(request);
        IdempotencyRecordId recordId =
                new IdempotencyRecordId(normalizedUserId, ENDPOINT, normalizedIdempotencyKey);

        // A completed replay remains valid after the temporary Redis hold is deleted.
        // The key is scoped to the normalized caller, endpoint and client-supplied key.
        IdempotencyRecord existing = idempotencyRecordRepository.findById(recordId).orElse(null);
        if (existing != null) return replayOrConflict(existing, requestHash);

        RedisSeatHoldStore.HoldDetails hold =
                redisSeatHoldStore.validateHold(request.holdToken(), normalizedUserId);
        BookingConfirmationTransactionService.TransactionResult result =
                transactionService.createBooking(hold, normalizedIdempotencyKey, requestHash);

        if (!result.replayed()) releaseHoldAfterCommit(request.holdToken(), normalizedUserId);
        return new ConfirmationResult(result.httpStatus(), result.response());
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

    private String normalizeIdempotencyKey(String idempotencyKey) {
        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            throw new InvalidHoldRequestException("Idempotency-Key must contain between one and 255 characters.");
        }
        String normalized = idempotencyKey.strip();
        if (normalized.length() > 255) {
            throw new InvalidHoldRequestException("Idempotency-Key must contain between one and 255 characters.");
        }
        return normalized;
    }

    private ConfirmationResult replayOrConflict(IdempotencyRecord record, String requestHash) {
        if (!record.getRequestHash().equals(requestHash)) {
            throw new IdempotencyConflictException("The Idempotency-Key was already used with a different request.");
        }
        if (record.getResponseStatus() == null || record.getResponseBody() == null) {
            throw new IllegalStateException("A committed idempotency record has no completed response.");
        }
        try {
            BookingResponse response = objectMapper.readValue(
                    objectMapper.writeValueAsString(record.getResponseBody()), BookingResponse.class);
            return new ConfirmationResult(record.getResponseStatus(), response);
        } catch (Exception exception) {
            throw new IllegalStateException("The stored idempotency response cannot be read.", exception);
        }
    }

    private void releaseHoldAfterCommit(String holdToken, String userId) {
        try {
            RedisSeatHoldStore.ReleaseResult result = redisSeatHoldStore.releaseHold(holdToken, userId);
            if (result == RedisSeatHoldStore.ReleaseResult.NOT_OWNER) {
                log.warn("Booking committed but Redis hold cleanup reported a different owner for token {}", holdToken);
            }
        } catch (RuntimeException exception) {
            log.warn("Booking committed but Redis hold cleanup failed for token {}", holdToken, exception);
        }
    }

    private String hashRequest(ConfirmBookingRequest request) {
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256")
                    .digest(request.holdToken().getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is not available.", exception);
        }
    }
}
