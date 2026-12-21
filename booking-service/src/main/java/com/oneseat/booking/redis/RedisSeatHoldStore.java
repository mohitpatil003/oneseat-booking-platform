package com.oneseat.booking.redis;

import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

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

    /**
     * Return values: 1 = released, 0 = missing/stale, -1 = wrong owner,
     * -2 = invalid stored metadata.
     */
    private static final String RELEASE_HOLD_LUA = """
            local storedMetadata = redis.call('GET', KEYS[1])
            if not storedMetadata or storedMetadata ~= ARGV[1] then
                return 0
            end

            local ok, metadata = pcall(cjson.decode, storedMetadata)
            if not ok or type(metadata) ~= 'table' then
                return -2
            end

            if metadata['holdToken'] ~= ARGV[2] then
                return 0
            end

            if metadata['userId'] ~= ARGV[3] then
                return -1
            end

            for i = 2, #KEYS do
                if redis.call('GET', KEYS[i]) == ARGV[2] then
                    redis.call('DEL', KEYS[i])
                end
            end

            if redis.call('GET', KEYS[1]) == ARGV[1] then
                redis.call('DEL', KEYS[1])
            end

            return 1
            """;

    private static final DefaultRedisScript<Long> RELEASE_HOLD_SCRIPT =
            new DefaultRedisScript<>(RELEASE_HOLD_LUA, Long.class);

    private final StringRedisTemplate redisTemplate;
    private final ObjectMapper objectMapper;

    public RedisSeatHoldStore(StringRedisTemplate redisTemplate, ObjectMapper objectMapper) {
        this.redisTemplate = redisTemplate;
        this.objectMapper = objectMapper;
    }

    public enum ReleaseResult {
        RELEASED,
        NOT_FOUND,
        NOT_OWNER
    }

    private record HoldMetadata(
            String holdToken,
            String eventId,
            String userId,
            List<String> seatIds,
            String expiresAt) {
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

    /**
     * Reads the metadata to determine the seat keys, then asks one Lua script
     * to recheck that exact metadata snapshot and compare-and-delete the keys.
     * The token's event prefix keeps every key in one Redis Cluster hash slot.
     */
    public ReleaseResult releaseHold(String holdToken, String userId) {
        if (userId == null || userId.isBlank()) {
            throw new IllegalArgumentException("userId must not be blank.");
        }

        UUID eventId = eventIdFromToken(holdToken);
        if (eventId == null) {
            return ReleaseResult.NOT_FOUND;
        }

        String metadataKey = tokenKey(eventId, holdToken);
        String metadataJson = redisTemplate.opsForValue().get(metadataKey);
        if (metadataJson == null) {
            return ReleaseResult.NOT_FOUND;
        }

        HoldMetadata metadata = readMetadata(metadataJson);
        if (!holdToken.equals(metadata.holdToken()) || !eventId.toString().equals(metadata.eventId())) {
            return ReleaseResult.NOT_FOUND;
        }

        List<UUID> seatIds = readSeatIds(metadata);
        List<String> keys = new ArrayList<>(seatIds.size() + 1);
        keys.add(metadataKey);
        for (UUID seatId : seatIds) {
            keys.add(seatKey(eventId, seatId));
        }

        Long result = redisTemplate.execute(
                RELEASE_HOLD_SCRIPT,
                keys,
                metadataJson,
                holdToken,
                userId);

        if (result == null) {
            throw new IllegalStateException("Redis returned no result for the hold-release operation.");
        }
        if (result == 1L) {
            return ReleaseResult.RELEASED;
        }
        if (result == 0L) {
            return ReleaseResult.NOT_FOUND;
        }
        if (result == -1L) {
            return ReleaseResult.NOT_OWNER;
        }
        throw new IllegalStateException("Redis could not validate the stored hold metadata.");
    }

    private UUID eventIdFromToken(String holdToken) {
        if (holdToken == null || holdToken.isBlank()) {
            return null;
        }

        int separator = holdToken.indexOf('.');
        if (separator <= 0 || separator != holdToken.lastIndexOf('.')) {
            return null;
        }

        String eventIdPart = holdToken.substring(0, separator);
        String tokenIdPart = holdToken.substring(separator + 1);
        try {
            UUID eventId = UUID.fromString(eventIdPart);
            UUID tokenId = UUID.fromString(tokenIdPart);
            if (!eventId.toString().equals(eventIdPart) || !tokenId.toString().equals(tokenIdPart)) {
                return null;
            }
            return eventId;
        } catch (IllegalArgumentException exception) {
            return null;
        }
    }

    private HoldMetadata readMetadata(String metadataJson) {
        try {
            return objectMapper.readValue(metadataJson, HoldMetadata.class);
        } catch (Exception exception) {
            throw new IllegalStateException("Stored Redis hold metadata is invalid.", exception);
        }
    }

    private List<UUID> readSeatIds(HoldMetadata metadata) {
        if (metadata.seatIds() == null || metadata.seatIds().isEmpty() || metadata.seatIds().size() > 4) {
            throw new IllegalStateException("Stored Redis hold metadata contains an invalid seat list.");
        }

        List<UUID> seatIds = new ArrayList<>(metadata.seatIds().size());
        for (String seatId : metadata.seatIds()) {
            try {
                seatIds.add(UUID.fromString(seatId));
            } catch (RuntimeException exception) {
                throw new IllegalStateException("Stored Redis hold metadata contains an invalid seat ID.", exception);
            }
        }
        if (new HashSet<>(seatIds).size() != seatIds.size()) {
            throw new IllegalStateException("Stored Redis hold metadata contains duplicate seat IDs.");
        }
        return seatIds;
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
