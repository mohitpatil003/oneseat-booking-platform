package com.oneseat.booking.entity;

import jakarta.persistence.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.Map;

@Entity
@Table(name = "idempotency_records")
public class IdempotencyRecord {
    @EmbeddedId
    private IdempotencyRecordId id;
    @Column(name = "request_hash", nullable = false, length = 128)
    private String requestHash;
    @Column(name = "response_status")
    private Integer responseStatus;
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "response_body", columnDefinition = "jsonb")
    private Map<String, Object> responseBody;
    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected IdempotencyRecord() {}

    public IdempotencyRecord(IdempotencyRecordId id, String requestHash,
                             Integer responseStatus, Map<String, Object> responseBody) {
        this.id = id;
        this.requestHash = requestHash;
        this.responseStatus = responseStatus;
        this.responseBody = responseBody;
        this.createdAt = Instant.now();
    }

    public IdempotencyRecordId getId() { return id; }
    public String getRequestHash() { return requestHash; }
    public Integer getResponseStatus() { return responseStatus; }
    public Map<String, Object> getResponseBody() { return responseBody; }
    public Instant getCreatedAt() { return createdAt; }

    public void complete(int status, Map<String, Object> body) {
        if (status < 200 || body == null || body.isEmpty()) {
            throw new IllegalArgumentException("A completed idempotency response needs a successful status and body.");
        }
        if (responseStatus != null || responseBody != null) {
            throw new IllegalStateException("The idempotency response is already complete.");
        }
        this.responseStatus = status;
        this.responseBody = Map.copyOf(body);
    }
}
