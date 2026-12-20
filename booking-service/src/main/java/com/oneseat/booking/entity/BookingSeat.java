
package com.oneseat.booking.entity;

import jakarta.persistence.*;

import java.time.Instant;

@Entity
@Table(name = "booking_seats")
public class BookingSeat {

    @EmbeddedId
    private BookingSeatId id;

    @Column(name = "event_id", nullable = false)
    private java.util.UUID eventId;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "released_at")
    private Instant releasedAt;

    protected BookingSeat() {
    }

    public BookingSeat(BookingSeatId id, java.util.UUID eventId) {
        this.id = id;
        this.eventId = eventId;
        this.createdAt = Instant.now();
    }

    public BookingSeatId getId() {
        return id;
    }

    public java.util.UUID getEventId() {
        return eventId;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getReleasedAt() {
        return releasedAt;
    }
}
