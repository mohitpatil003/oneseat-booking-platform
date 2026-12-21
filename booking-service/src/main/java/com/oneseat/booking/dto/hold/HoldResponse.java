package com.oneseat.booking.dto.hold;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record HoldResponse(
        String holdToken,
        UUID eventId,
        List<UUID> seatIds,
        Instant expiresAt) {
}
