
package com.oneseat.booking.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

import java.io.Serializable;
import java.util.Objects;
import java.util.UUID;

@Embeddable
public class IdempotencyRecordId implements Serializable {

    @Column(name = "user_id")
    private UUID userId;

    @Column(name = "endpoint")
    private String endpoint;

    @Column(name = "idempotency_key")
    private String idempotencyKey;

    protected IdempotencyRecordId() {
    }

    public IdempotencyRecordId(UUID userId, String endpoint,
                               String idempotencyKey) {
        this.userId = userId;
        this.endpoint = endpoint;
        this.idempotencyKey = idempotencyKey;
    }

    public UUID getUserId() {
        return userId;
    }

    public String getEndpoint() {
        return endpoint;
    }

    public String getIdempotencyKey() {
        return idempotencyKey;
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) return true;
        if (!(other instanceof IdempotencyRecordId that)) return false;
        return Objects.equals(userId, that.userId)
                && Objects.equals(endpoint, that.endpoint)
                && Objects.equals(idempotencyKey, that.idempotencyKey);
    }

    @Override
    public int hashCode() {
        return Objects.hash(userId, endpoint, idempotencyKey);
    }
}
