package com.oneseat.booking.redis;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;
import tools.jackson.databind.ObjectMapper;

import java.time.Duration;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@Testcontainers
class RedisSeatHoldStoreIntegrationTest {

    @Container
    private static final GenericContainer<?> REDIS =
            new GenericContainer<>(DockerImageName.parse("redis:7-alpine"))
                    .withExposedPorts(6379);

    private static LettuceConnectionFactory connectionFactory;
    private static StringRedisTemplate redisTemplate;
    private static RedisSeatHoldStore seatHoldStore;

    @BeforeAll
    static void setUpRedisClient() {
        connectionFactory = new LettuceConnectionFactory(REDIS.getHost(), REDIS.getMappedPort(6379));
        connectionFactory.afterPropertiesSet();
        redisTemplate = new StringRedisTemplate(connectionFactory);
        redisTemplate.afterPropertiesSet();
        seatHoldStore = new RedisSeatHoldStore(redisTemplate, new ObjectMapper());
    }

    @AfterAll
    static void closeRedisClient() {
        if (connectionFactory != null) {
            connectionFactory.destroy();
        }
    }

    @Test
    void firstHolderWinsAndSecondHolderCannotAcquireTheSameSeat() {
        UUID eventId = UUID.randomUUID();
        UUID seatId = UUID.randomUUID();
        String firstToken = UUID.randomUUID().toString();
        String secondToken = UUID.randomUUID().toString();

        assertThat(seatHoldStore.tryHoldSeats(eventId, List.of(seatId), firstToken,
                metadata(firstToken, eventId, "user-one", List.of(seatId)), Duration.ofMinutes(5))).isTrue();
        assertThat(seatHoldStore.tryHoldSeats(eventId, List.of(seatId), secondToken,
                metadata(secondToken, eventId, "user-two", List.of(seatId)), Duration.ofMinutes(5))).isFalse();

        assertThat(redisTemplate.opsForValue().get(seatKey(eventId, seatId))).isEqualTo(firstToken);
        assertThat(redisTemplate.opsForValue().get(tokenKey(eventId, firstToken)))
                .contains("\"userId\":\"user-one\"")
                .contains(seatId.toString());
        assertThat(redisTemplate.opsForValue().get(tokenKey(eventId, secondToken))).isNull();
    }

    @Test
    void holdExpiresAfterItsTtlAndAnotherHolderCanAcquireTheSeat() throws InterruptedException {
        UUID eventId = UUID.randomUUID();
        UUID seatId = UUID.randomUUID();
        String firstToken = UUID.randomUUID().toString();
        String secondToken = UUID.randomUUID().toString();
        Duration shortTtl = Duration.ofMillis(300);

        assertThat(seatHoldStore.tryHoldSeats(eventId, List.of(seatId), firstToken,
                metadata(firstToken, eventId, "user-one", List.of(seatId)), shortTtl)).isTrue();

        String seatKey = seatKey(eventId, seatId);
        String metadataKey = tokenKey(eventId, firstToken);
        long deadline = System.nanoTime() + Duration.ofSeconds(5).toNanos();
        while ((Boolean.TRUE.equals(redisTemplate.hasKey(seatKey))
                || Boolean.TRUE.equals(redisTemplate.hasKey(metadataKey)))
                && System.nanoTime() < deadline) {
            Thread.sleep(20);
        }

        assertThat(redisTemplate.opsForValue().get(seatKey)).isNull();
        assertThat(redisTemplate.opsForValue().get(metadataKey)).isNull();
        assertThat(seatHoldStore.tryHoldSeats(eventId, List.of(seatId), secondToken,
                metadata(secondToken, eventId, "user-two", List.of(seatId)), Duration.ofMinutes(5))).isTrue();
        assertThat(redisTemplate.opsForValue().get(seatKey)).isEqualTo(secondToken);
    }

    @Test
    void multiSeatReservationIsAllOrNothingWhenOneRequestedSeatIsAlreadyHeld() {
        UUID eventId = UUID.randomUUID();
        UUID availableSeatId = UUID.randomUUID();
        UUID occupiedSeatId = UUID.randomUUID();
        String existingToken = UUID.randomUUID().toString();
        String attemptedToken = UUID.randomUUID().toString();

        assertThat(seatHoldStore.tryHoldSeats(eventId, List.of(occupiedSeatId), existingToken,
                metadata(existingToken, eventId, "existing-user", List.of(occupiedSeatId)),
                Duration.ofMinutes(5))).isTrue();

        assertThat(seatHoldStore.tryHoldSeats(eventId, List.of(availableSeatId, occupiedSeatId), attemptedToken,
                metadata(attemptedToken, eventId, "new-user", List.of(availableSeatId, occupiedSeatId)),
                Duration.ofMinutes(5))).isFalse();

        assertThat(redisTemplate.opsForValue().get(seatKey(eventId, availableSeatId))).isNull();
        assertThat(redisTemplate.opsForValue().get(seatKey(eventId, occupiedSeatId))).isEqualTo(existingToken);
        assertThat(redisTemplate.opsForValue().get(tokenKey(eventId, attemptedToken))).isNull();
    }

    @Test
    void concurrentOverlappingFourSeatHoldsAllowOnlyOneCompleteReservation() throws Exception {
        UUID eventId = UUID.randomUUID();
        List<UUID> firstSeatIds = List.of(
                UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID());
        List<UUID> secondSeatIds = List.of(
                firstSeatIds.get(2), firstSeatIds.get(3), UUID.randomUUID(), UUID.randomUUID());
        String firstToken = routableToken(eventId);
        String secondToken = routableToken(eventId);

        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService executor = Executors.newFixedThreadPool(2);

        try {
            Future<Boolean> firstAttempt = executor.submit(() -> {
                ready.countDown();
                if (!start.await(10, TimeUnit.SECONDS)) {
                    throw new IllegalStateException("Timed out waiting to start the first Redis hold attempt.");
                }
                return seatHoldStore.tryHoldSeats(
                        eventId, firstSeatIds, firstToken,
                        metadata(firstToken, eventId, "user-one", firstSeatIds), Duration.ofMinutes(5));
            });
            Future<Boolean> secondAttempt = executor.submit(() -> {
                ready.countDown();
                if (!start.await(10, TimeUnit.SECONDS)) {
                    throw new IllegalStateException("Timed out waiting to start the second Redis hold attempt.");
                }
                return seatHoldStore.tryHoldSeats(
                        eventId, secondSeatIds, secondToken,
                        metadata(secondToken, eventId, "user-two", secondSeatIds), Duration.ofMinutes(5));
            });

            assertThat(ready.await(10, TimeUnit.SECONDS)).isTrue();
            start.countDown();

            boolean firstWon = firstAttempt.get(10, TimeUnit.SECONDS);
            boolean secondWon = secondAttempt.get(10, TimeUnit.SECONDS);
            assertThat(firstWon).isNotEqualTo(secondWon);

            String winningToken = firstWon ? firstToken : secondToken;
            String losingToken = firstWon ? secondToken : firstToken;
            List<UUID> winningSeatIds = firstWon ? firstSeatIds : secondSeatIds;
            List<UUID> allRequestedSeatIds = new java.util.ArrayList<>(firstSeatIds);
            for (UUID seatId : secondSeatIds) {
                if (!allRequestedSeatIds.contains(seatId)) allRequestedSeatIds.add(seatId);
            }

            for (UUID seatId : allRequestedSeatIds) {
                String expectedValue = winningSeatIds.contains(seatId) ? winningToken : null;
                assertThat(redisTemplate.opsForValue().get(seatKey(eventId, seatId)))
                        .as("seat key for %s", seatId)
                        .isEqualTo(expectedValue);
            }

            assertThat(redisTemplate.opsForValue().get(tokenKey(eventId, winningToken))).isNotNull();
            assertThat(redisTemplate.opsForValue().get(tokenKey(eventId, losingToken))).isNull();
        } finally {
            start.countDown();
            executor.shutdownNow();
        }
    }

    private String metadata(String token, UUID eventId, String userId, List<UUID> seatIds) {
        return "{\"holdToken\":\"" + token + "\",\"eventId\":\"" + eventId
                + "\",\"userId\":\"" + userId + "\",\"seatIds\":[\""
                + String.join("\",\"", seatIds.stream().map(UUID::toString).toList())
                + "\"],\"expiresAt\":\"2026-12-21T00:00:00Z\"}";
    }

    private String seatKey(UUID eventId, UUID seatId) {
        return "oneseat:hold:{" + eventId + "}:seat:" + seatId;
    }

    private String tokenKey(UUID eventId, String holdToken) {
        return "oneseat:hold:{" + eventId + "}:token:" + holdToken;
    }

    @Test
    void ownerCanReleaseAllSeatsInAMultiSeatHold() {
        UUID eventId = UUID.randomUUID();
        List<UUID> seatIds = List.of(UUID.randomUUID(), UUID.randomUUID(),
                UUID.randomUUID(), UUID.randomUUID());
        String holdToken = routableToken(eventId);

        assertThat(seatHoldStore.tryHoldSeats(eventId, seatIds, holdToken,
                metadata(holdToken, eventId, "user-one", seatIds), Duration.ofMinutes(5))).isTrue();

        assertThat(seatHoldStore.releaseHold(holdToken, "user-one"))
                .isEqualTo(RedisSeatHoldStore.ReleaseResult.RELEASED);
        seatIds.forEach(seatId ->
                assertThat(redisTemplate.opsForValue().get(seatKey(eventId, seatId))).isNull());
        assertThat(redisTemplate.opsForValue().get(tokenKey(eventId, holdToken))).isNull();
        assertThat(seatHoldStore.releaseHold(holdToken, "user-one"))
                .isEqualTo(RedisSeatHoldStore.ReleaseResult.NOT_FOUND);
    }

    @Test
    void releaseByAnotherUserDoesNotDeleteTheHold() {
        UUID eventId = UUID.randomUUID();
        UUID seatId = UUID.randomUUID();
        String holdToken = routableToken(eventId);

        assertThat(seatHoldStore.tryHoldSeats(eventId, List.of(seatId), holdToken,
                metadata(holdToken, eventId, "user-one", List.of(seatId)), Duration.ofMinutes(5))).isTrue();

        assertThat(seatHoldStore.releaseHold(holdToken, "user-two"))
                .isEqualTo(RedisSeatHoldStore.ReleaseResult.NOT_OWNER);
        assertThat(redisTemplate.opsForValue().get(seatKey(eventId, seatId))).isEqualTo(holdToken);
        assertThat(redisTemplate.opsForValue().get(tokenKey(eventId, holdToken))).isNotNull();
    }

    @Test
    void staleReleaseCannotDeleteASeatNowOwnedByANewerHold() {
        UUID eventId = UUID.randomUUID();
        UUID seatId = UUID.randomUUID();
        String oldToken = routableToken(eventId);
        String newerToken = routableToken(eventId);

        assertThat(seatHoldStore.tryHoldSeats(eventId, List.of(seatId), oldToken,
                metadata(oldToken, eventId, "user-one", List.of(seatId)), Duration.ofMinutes(5))).isTrue();

        // Simulate a newer owner taking the seat while stale metadata still exists.
        redisTemplate.opsForValue().set(seatKey(eventId, seatId), newerToken);

        assertThat(seatHoldStore.releaseHold(oldToken, "user-one"))
                .isEqualTo(RedisSeatHoldStore.ReleaseResult.RELEASED);
        assertThat(redisTemplate.opsForValue().get(seatKey(eventId, seatId))).isEqualTo(newerToken);
        assertThat(redisTemplate.opsForValue().get(tokenKey(eventId, oldToken))).isNull();
    }

    @Test
    void expiredOrMalformedHoldTokensAreReportedAsNotFound() throws InterruptedException {
        UUID eventId = UUID.randomUUID();
        UUID seatId = UUID.randomUUID();
        String holdToken = routableToken(eventId);
        Duration shortTtl = Duration.ofMillis(250);

        assertThat(seatHoldStore.tryHoldSeats(eventId, List.of(seatId), holdToken,
                metadata(holdToken, eventId, "user-one", List.of(seatId)), shortTtl)).isTrue();

        String metadataKey = tokenKey(eventId, holdToken);
        long deadline = System.nanoTime() + Duration.ofSeconds(5).toNanos();
        while (Boolean.TRUE.equals(redisTemplate.hasKey(metadataKey)) && System.nanoTime() < deadline) {
            Thread.sleep(20);
        }

        String newerToken = routableToken(eventId);
        assertThat(seatHoldStore.tryHoldSeats(eventId, List.of(seatId), newerToken,
                metadata(newerToken, eventId, "user-two", List.of(seatId)), Duration.ofMinutes(5))).isTrue();

        assertThat(seatHoldStore.releaseHold(holdToken, "user-one"))
                .isEqualTo(RedisSeatHoldStore.ReleaseResult.NOT_FOUND);
        assertThat(redisTemplate.opsForValue().get(seatKey(eventId, seatId))).isEqualTo(newerToken);
        assertThat(seatHoldStore.releaseHold("not-a-valid-token", "user-one"))
                .isEqualTo(RedisSeatHoldStore.ReleaseResult.NOT_FOUND);
    }

    private String routableToken(UUID eventId) {
        return eventId + "." + UUID.randomUUID();
    }

}
