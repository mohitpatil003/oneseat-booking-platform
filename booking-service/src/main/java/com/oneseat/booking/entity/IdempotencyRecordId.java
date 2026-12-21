package com.oneseat.booking.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

import java.io.Serializable;
import java.util.Objects;

@Embeddable
public class IdempotencyRecordId implements Serializable {

    @Column(name = "user_id", length = 255)
    private String userId;

    @Column(name = "endpoint", length = 255)
    private String endpoint;

    @Column(name = "idempotency_key", length = 255)
    private String idempotencyKey;

    protected IdempotencyRecordId() {
    }

    public IdempotencyRecordId(String userId, String endpoint, String idempotencyKey) {
        this.userId = userId;
        this.endpoint = endpoint;
        this.idempotencyKey = idempotencyKey;
    }

    public String getUserId() {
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
