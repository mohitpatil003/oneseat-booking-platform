package com.oneseat.booking.dto.event;

import java.util.List;
import java.util.UUID;

public record SeatAvailabilityResponse(UUID eventId, List<SeatResponse> seats) {
}
