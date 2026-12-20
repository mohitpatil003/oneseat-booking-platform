
package com.oneseat.booking.entity;

import jakarta.persistence.*;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "seats",
        uniqueConstraints = @UniqueConstraint(
                name = "uq_seats_event_label",
                columnNames = {"event_id", "label"}))
public class Seat {

    @Id
    private UUID id;

    @Column(name = "event_id", nullable = false)
    private UUID eventId;

    @Column(nullable = false, length = 50)
    private String label;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected Seat() {
    }

    public Seat(UUID id, UUID eventId, String label) {
        this.id = id;
        this.eventId = eventId;
        this.label = label;
        this.createdAt = Instant.now();
    }

    public UUID getId() {
        return id;
    }

    public UUID getEventId() {
        return eventId;
    }

    public String getLabel() {
        return label;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
