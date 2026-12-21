package com.oneseat.booking.dto.booking;

import com.oneseat.booking.entity.BookingStatus;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record BookingResponse(
        UUID bookingId,
        UUID eventId,
        String userId,
        List<UUID> seatIds,
        Long amountCents,
        BookingStatus status,
        Instant createdAt) {
}
