package com.oneseat.booking.service;

import com.oneseat.booking.PostgresRedisIntegrationTest;
import com.oneseat.booking.dto.booking.BookingResponse;
import com.oneseat.booking.dto.booking.ConfirmBookingRequest;
import com.oneseat.booking.entity.*;
import com.oneseat.booking.exception.HoldOwnershipException;
import com.oneseat.booking.exception.IdempotencyConflictException;
import com.oneseat.booking.exception.ResourceNotFoundException;
import com.oneseat.booking.exception.SeatUnavailableException;
import com.oneseat.booking.redis.RedisSeatHoldStore;
import com.oneseat.booking.repository.*;
import com.oneseat.booking.service.impl.BookingConfirmationTransactionService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import tools.jackson.databind.ObjectMapper;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class BookingConfirmationServiceIntegrationTest extends PostgresRedisIntegrationTest {

    @Autowired
    private BookingConfirmationService bookingConfirmationService;

    @Autowired
    private BookingQueryService bookingQueryService;

    @Autowired
    private BookingConfirmationTransactionService transactionService;

    @Autowired
    private RedisSeatHoldStore redisSeatHoldStore;

    @Autowired
    private EventRepository eventRepository;

    @Autowired
    private SeatRepository seatRepository;

    @Autowired
    private BookingRepository bookingRepository;

    @Autowired
    private BookingSeatRepository bookingSeatRepository;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void shouldCreatePendingBookingAndReleaseRedisHoldAfterCommit() throws Exception {
        TestEvent event = createEvent(2);
        String token = createHold(event, "user-one", Duration.ofMinutes(5));

        BookingConfirmationService.ConfirmationResult result =
                bookingConfirmationService.confirm(
                        "user-one", "confirm-happy-" + UUID.randomUUID(), new ConfirmBookingRequest(token));

        assertThat(result.httpStatus()).isEqualTo(201);
        assertThat(result.booking().eventId()).isEqualTo(event.eventId());
        assertThat(result.booking().userId()).isEqualTo("user-one");
        assertThat(result.booking().seatIds()).containsExactlyInAnyOrderElementsOf(event.seatIds());
        assertThat(result.booking().amountCents()).isEqualTo(2_000L);
        assertThat(result.booking().status()).isEqualTo(BookingStatus.PENDING);
        assertThat(bookingRepository.findByEventIdAndStatus(event.eventId(), BookingStatus.PENDING))
                .hasSize(1);
        assertThat(bookingSeatRepository.findByEventIdAndReleasedAtIsNull(event.eventId()))
                .hasSize(2);
        assertThatThrownBy(() -> redisSeatHoldStore.validateHold(token, "user-one"))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void shouldReturnNotFoundForExpiredHold() throws Exception {
        TestEvent event = createEvent(1);
        String token = createHold(event, "user-one", Duration.ofMillis(200));
        Thread.sleep(350);

        assertThatThrownBy(() -> bookingConfirmationService.confirm(
                "user-one", "expired-" + UUID.randomUUID(), new ConfirmBookingRequest(token)))
                .isInstanceOf(ResourceNotFoundException.class);
        assertThat(bookingRepository.findByEventIdAndStatus(event.eventId(), BookingStatus.PENDING)).isEmpty();
    }

    @Test
    void shouldRejectWrongTokenForExistingHoldWithoutConsumingOriginalHold() throws Exception {
        TestEvent event = createEvent(1);
        String validToken = createHold(event, "user-one", Duration.ofMinutes(5));
        String wrongToken = event.eventId() + "." + UUID.randomUUID();

        assertThat(wrongToken).isNotEqualTo(validToken);
        assertThatThrownBy(() -> bookingConfirmationService.confirm(
                "user-one", "wrong-token-" + UUID.randomUUID(), new ConfirmBookingRequest(wrongToken)))
                .isInstanceOf(ResourceNotFoundException.class);

        assertThat(bookingRepository.findByEventIdAndStatus(event.eventId(), BookingStatus.PENDING)).isEmpty();
        assertThat(redisSeatHoldStore.validateHold(validToken, "user-one").seatIds())
                .containsExactly(event.seatIds().getFirst());
    }

    @Test
    void shouldRejectAnotherUsersHold() throws Exception {
        TestEvent event = createEvent(1);
        String token = createHold(event, "user-one", Duration.ofMinutes(5));

        assertThatThrownBy(() -> bookingConfirmationService.confirm(
                "user-two", "wrong-owner-" + UUID.randomUUID(), new ConfirmBookingRequest(token)))
                .isInstanceOf(HoldOwnershipException.class);
        assertThat(bookingRepository.findByEventIdAndStatus(event.eventId(), BookingStatus.PENDING)).isEmpty();
    }

    @Test
    void shouldRejectHoldWithLessThanTenSecondsRemaining() throws Exception {
        TestEvent event = createEvent(1);
        String token = createHold(event, "user-one", Duration.ofSeconds(8));

        assertThatThrownBy(() -> bookingConfirmationService.confirm(
                "user-one", "short-ttl-" + UUID.randomUUID(), new ConfirmBookingRequest(token)))
                .isInstanceOf(SeatUnavailableException.class);
        assertThat(bookingRepository.findByEventIdAndStatus(event.eventId(), BookingStatus.PENDING)).isEmpty();
    }

    @Test
    void shouldReplaySameRequestAfterRedisHoldHasBeenReleasedAndRejectDifferentBody() throws Exception {
        TestEvent firstEvent = createEvent(1);
        String firstToken = createHold(firstEvent, "user-one", Duration.ofMinutes(5));
        String idempotencyKey = "replay-" + UUID.randomUUID();

        BookingConfirmationService.ConfirmationResult first =
                bookingConfirmationService.confirm(
                        "user-one", idempotencyKey, new ConfirmBookingRequest(firstToken));
        BookingConfirmationService.ConfirmationResult replay =
                bookingConfirmationService.confirm(
                        "user-one", idempotencyKey, new ConfirmBookingRequest(firstToken));

        assertThat(first.httpStatus()).isEqualTo(201);
        assertThat(replay.httpStatus()).isEqualTo(201);
        assertThat(replay.booking()).isEqualTo(first.booking());
        assertThat(bookingRepository.findByEventIdAndStatus(firstEvent.eventId(), BookingStatus.PENDING))
                .hasSize(1);

        TestEvent secondEvent = createEvent(1);
        String secondToken = createHold(secondEvent, "user-one", Duration.ofMinutes(5));
        assertThatThrownBy(() -> bookingConfirmationService.confirm(
                "user-one", idempotencyKey, new ConfirmBookingRequest(secondToken)))
                .isInstanceOf(IdempotencyConflictException.class);
    }

    @Test
    void shouldRollbackBookingAndKeepRedisHoldWhenDatabaseSeatClaimAlreadyExists() throws Exception {
        TestEvent event = createEvent(1);
        UUID existingBookingId = UUID.randomUUID();
        bookingRepository.saveAndFlush(new Booking(
                existingBookingId, event.eventId(), "existing-user", BookingStatus.CONFIRMED, 1_000L));
        bookingSeatRepository.saveAndFlush(
                new BookingSeat(new BookingSeatId(existingBookingId, event.seatIds().getFirst()), event.eventId()));

        String token = createHold(event, "user-one", Duration.ofMinutes(5));
        assertThatThrownBy(() -> bookingConfirmationService.confirm(
                "user-one", "already-claimed-" + UUID.randomUUID(), new ConfirmBookingRequest(token)))
                .isInstanceOf(DataIntegrityViolationException.class);

        assertThat(bookingRepository.findByEventIdAndStatus(event.eventId(), BookingStatus.CONFIRMED))
                .hasSize(1);
        assertThat(bookingRepository.findByEventIdAndStatus(event.eventId(), BookingStatus.PENDING)).isEmpty();
        assertThat(bookingSeatRepository.findByEventIdAndReleasedAtIsNull(event.eventId()))
                .hasSize(1);
        assertThat(redisSeatHoldStore.validateHold(token, "user-one").seatIds())
                .containsExactly(event.seatIds().getFirst());
    }

    @Test
    void databaseUniqueConstraintAllowsOnlyOneOfTenBookingsWhenRedisIsClearedAfterValidation() throws Exception {
        TestEvent event = createEvent(1);
        String token = createHold(event, "user-one", Duration.ofMinutes(5));
        RedisSeatHoldStore.HoldDetails validatedHold = redisSeatHoldStore.validateHold(token, "user-one");

        // Simulate Redis disappearing after successful validation. All contenders
        // use the already validated snapshot; PostgreSQL must decide the winner.
        assertThat(redisSeatHoldStore.releaseHold(token, "user-one"))
                .isEqualTo(RedisSeatHoldStore.ReleaseResult.RELEASED);

        int contenders = 10;
        ExecutorService executor = Executors.newFixedThreadPool(contenders);
        CountDownLatch ready = new CountDownLatch(contenders);
        CountDownLatch start = new CountDownLatch(1);
        try {
            List<Future<Boolean>> attempts = java.util.stream.IntStream.range(0, contenders)
                    .mapToObj(index -> executor.submit(() -> {
                        ready.countDown();
                        if (!start.await(10, TimeUnit.SECONDS)) {
                            throw new IllegalStateException("Timed out waiting to start the booking race.");
                        }
                        try {
                            transactionService.createBooking(
                                    validatedHold,
                                    "race-" + index + "-" + UUID.randomUUID(),
                                    "request-hash-" + index);
                            return true;
                        } catch (DataIntegrityViolationException exception) {
                            return false;
                        }
                    }))
                    .toList();

            assertThat(ready.await(10, TimeUnit.SECONDS)).isTrue();
            start.countDown();

            long successfulBookings = 0;
            for (Future<Boolean> attempt : attempts) {
                if (attempt.get(30, TimeUnit.SECONDS)) successfulBookings++;
            }

            assertThat(successfulBookings).isEqualTo(1);
            assertThat(bookingRepository.findByEventIdAndStatus(event.eventId(), BookingStatus.PENDING))
                    .hasSize(1);
            assertThat(bookingSeatRepository.findByEventIdAndReleasedAtIsNull(event.eventId()))
                    .hasSize(1);
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    void concurrentRequestsWithTheSameIdempotencyKeyCreateOnlyOneBookingAndReplayTheResult() throws Exception {
        TestEvent event = createEvent(1);
        String token = createHold(event, "user-one", Duration.ofMinutes(5));
        RedisSeatHoldStore.HoldDetails validatedHold = redisSeatHoldStore.validateHold(token, "user-one");

        int contenders = 2;
        ExecutorService executor = Executors.newFixedThreadPool(contenders);
        CountDownLatch ready = new CountDownLatch(contenders);
        CountDownLatch start = new CountDownLatch(1);
        String key = "same-key-" + UUID.randomUUID();
        String hash = "same-request-hash";
        try {
            List<Future<BookingConfirmationTransactionService.TransactionResult>> attempts =
                    java.util.stream.IntStream.range(0, contenders)
                            .mapToObj(index -> executor.submit(() -> {
                                ready.countDown();
                                if (!start.await(10, TimeUnit.SECONDS)) {
                                    throw new IllegalStateException("Timed out waiting to start idempotency race.");
                                }
                                return transactionService.createBooking(validatedHold, key, hash);
                            }))
                            .toList();

            assertThat(ready.await(10, TimeUnit.SECONDS)).isTrue();
            start.countDown();

            BookingConfirmationTransactionService.TransactionResult first =
                    attempts.get(0).get(30, TimeUnit.SECONDS);
            BookingConfirmationTransactionService.TransactionResult second =
                    attempts.get(1).get(30, TimeUnit.SECONDS);

            assertThat(List.of(first.replayed(), second.replayed()))
                    .containsExactlyInAnyOrder(false, true);
            assertThat(first.response()).isEqualTo(second.response());
            assertThat(bookingRepository.findByEventIdAndStatus(event.eventId(), BookingStatus.PENDING))
                    .hasSize(1);
            assertThat(bookingSeatRepository.findByEventIdAndReleasedAtIsNull(event.eventId()))
                    .hasSize(1);
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    void shouldRetrievePersistedBookingAndItsSeatIdsForOwner() throws Exception {
        TestEvent event = createEvent(2);
        String token = createHold(event, "user-one", Duration.ofMinutes(5));
        BookingConfirmationService.ConfirmationResult confirmation = bookingConfirmationService.confirm(
                "user-one", "query-booking-" + UUID.randomUUID(), new ConfirmBookingRequest(token));

        BookingResponse retrieved = bookingQueryService.getBooking("user-one", confirmation.booking().bookingId());

        assertThat(retrieved.bookingId()).isEqualTo(confirmation.booking().bookingId());
        assertThat(retrieved.eventId()).isEqualTo(event.eventId());
        assertThat(retrieved.userId()).isEqualTo("user-one");
        assertThat(retrieved.amountCents()).isEqualTo(confirmation.booking().amountCents());
        assertThat(retrieved.status()).isEqualTo(BookingStatus.PENDING);
        assertThat(retrieved.createdAt()).isNotNull();
        assertThat(retrieved.seatIds()).containsExactlyInAnyOrderElementsOf(event.seatIds());
    }

    private TestEvent createEvent(int numberOfSeats) {
        UUID eventId = UUID.randomUUID();
        eventRepository.saveAndFlush(new Event(
                eventId, "Confirmation Integration Test", Instant.now().plusSeconds(3600), numberOfSeats));
        List<UUID> seatIds = java.util.stream.IntStream.range(0, numberOfSeats)
                .mapToObj(index -> UUID.randomUUID())
                .toList();
        seatRepository.saveAllAndFlush(java.util.stream.IntStream.range(0, numberOfSeats)
                .mapToObj(index -> new Seat(seatIds.get(index), eventId, "S" + (index + 1)))
                .toList());
        return new TestEvent(eventId, seatIds);
    }

    private String createHold(TestEvent event, String userId, Duration ttl) throws Exception {
        String token = event.eventId() + "." + UUID.randomUUID();
        String metadata = objectMapper.writeValueAsString(Map.of(
                "holdToken", token,
                "eventId", event.eventId().toString(),
                "userId", userId,
                "seatIds", event.seatIds().stream().map(UUID::toString).toList(),
                "expiresAt", Instant.now().plus(ttl).toString()));
        assertThat(redisSeatHoldStore.tryHoldSeats(
                event.eventId(), event.seatIds(), token, metadata, ttl)).isTrue();
        return token;
    }

    private record TestEvent(UUID eventId, List<UUID> seatIds) {
    }
}
