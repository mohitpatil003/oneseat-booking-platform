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

import java.time.Duration;
import java.util.List;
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
        seatHoldStore = new RedisSeatHoldStore(redisTemplate);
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
}
