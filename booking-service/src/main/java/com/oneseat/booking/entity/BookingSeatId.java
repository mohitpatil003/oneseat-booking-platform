
package com.oneseat.booking.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

import java.io.Serializable;
import java.util.Objects;
import java.util.UUID;

@Embeddable
public class BookingSeatId implements Serializable {

    @Column(name = "booking_id")
    private UUID bookingId;

    @Column(name = "seat_id")
    private UUID seatId;

    protected BookingSeatId() {
    }

    public BookingSeatId(UUID bookingId, UUID seatId) {
        this.bookingId = bookingId;
        this.seatId = seatId;
    }

    public UUID getBookingId() {
        return bookingId;
    }

    public UUID getSeatId() {
        return seatId;
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) return true;
        if (!(other instanceof BookingSeatId that)) return false;
        return Objects.equals(bookingId, that.bookingId)
                && Objects.equals(seatId, that.seatId);
    }

    @Override
    public int hashCode() {
        return Objects.hash(bookingId, seatId);
    }
}
