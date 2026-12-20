
package com.oneseat.booking.entity;

import jakarta.persistence.*;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "events")
public class Event {

    @Id
    private UUID id;

    @Column(nullable = false, length = 255)
    private String name;

    @Column(name = "starts_at", nullable = false)
    private Instant startsAt;

    @Column(name = "seat_count", nullable = false)
    private Integer seatCount;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected Event() {
    }

    public Event(UUID id, String name, Instant startsAt, Integer seatCount) {
        this.id = id;
        this.name = name;
        this.startsAt = startsAt;
        this.seatCount = seatCount;
        this.createdAt = Instant.now();
    }

    public UUID getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public Instant getStartsAt() {
        return startsAt;
    }

    public Integer getSeatCount() {
        return seatCount;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
