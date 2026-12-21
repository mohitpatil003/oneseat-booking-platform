package com.oneseat.booking.redis;

import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * Persists temporary seat ownership in Redis. PostgreSQL remains the source of
 * truth for durable booking-seat claims.
 */
@Component
public class RedisSeatHoldStore {

    /**
     * All keys use the same event hash tag, so Redis Cluster places them in one
     * hash slot. The script checks every key before writing any of them, making
     * a multi-seat reservation all-or-nothing.
     */
    private static final String CREATE_HOLD_LUA = """
            for i = 1, #KEYS do
                if redis.call('EXISTS', KEYS[i]) == 1 then
                    return 0
                end
            end

            for i = 1, #KEYS - 1 do
                redis.call('SET', KEYS[i], ARGV[1], 'NX', 'PX', ARGV[2])
            end

            redis.call('SET', KEYS[#KEYS], ARGV[3], 'NX', 'PX', ARGV[2])
            return 1
            """;

    private static final DefaultRedisScript<Long> CREATE_HOLD_SCRIPT =
            new DefaultRedisScript<>(CREATE_HOLD_LUA, Long.class);

    private final StringRedisTemplate redisTemplate;

    public RedisSeatHoldStore(StringRedisTemplate redisTemplate) {
        this.redisTemplate = redisTemplate;
    }

    /**
     * Attempts to acquire all requested seats and store the token metadata with
     * the same TTL. Returns false if any seat key or the token key already exists.
     */
    public boolean tryHoldSeats(
            UUID eventId,
            List<UUID> seatIds,
            String holdToken,
            String metadataJson,
            Duration ttl) {

        validate(eventId, seatIds, holdToken, metadataJson, ttl);

        List<String> keys = new ArrayList<>(seatIds.size() + 1);
        for (UUID seatId : seatIds) {
            keys.add(seatKey(eventId, seatId));
        }
        keys.add(tokenKey(eventId, holdToken));

        Long result = redisTemplate.execute(
                CREATE_HOLD_SCRIPT,
                keys,
                holdToken,
                Long.toString(ttl.toMillis()),
                metadataJson);

        if (result == null) {
            throw new IllegalStateException("Redis returned no result for the seat-hold operation.");
        }
        return result == 1L;
    }

    private void validate(
            UUID eventId,
            List<UUID> seatIds,
            String holdToken,
            String metadataJson,
            Duration ttl) {
        Objects.requireNonNull(eventId, "eventId must not be null");
        Objects.requireNonNull(seatIds, "seatIds must not be null");
        Objects.requireNonNull(ttl, "ttl must not be null");

        if (seatIds.isEmpty() || seatIds.size() > 4) {
            throw new IllegalArgumentException("A hold must contain between one and four seats.");
        }
        if (seatIds.stream().anyMatch(Objects::isNull)) {
            throw new IllegalArgumentException("Seat IDs must not contain null values.");
        }
        Set<UUID> uniqueSeatIds = new HashSet<>(seatIds);
        if (uniqueSeatIds.size() != seatIds.size()) {
            throw new IllegalArgumentException("Seat IDs must be unique.");
        }
        if (holdToken == null || holdToken.isBlank()) {
            throw new IllegalArgumentException("Hold token must not be blank.");
        }
        if (metadataJson == null || metadataJson.isBlank()) {
            throw new IllegalArgumentException("Hold metadata must not be blank.");
        }
        if (ttl.isZero() || ttl.isNegative() || ttl.toMillis() < 1) {
            throw new IllegalArgumentException("Hold TTL must be at least one millisecond.");
        }
    }

    private String seatKey(UUID eventId, UUID seatId) {
        return "oneseat:hold:{" + eventId + "}:seat:" + seatId;
    }

    private String tokenKey(UUID eventId, String holdToken) {
        return "oneseat:hold:{" + eventId + "}:token:" + holdToken;
    }
}
