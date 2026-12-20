package com.oneseat.booking.dto.event;

import java.util.UUID;

public record SeatResponse(UUID seatId, String label, Status status) {
    public enum Status { AVAILABLE, HELD, SOLD }
}
