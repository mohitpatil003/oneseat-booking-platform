package com.oneseat.booking.service;

import com.oneseat.booking.dto.event.SeatAvailabilityResponse;
import java.util.UUID;

public interface SeatAvailabilityService {

    SeatAvailabilityResponse getSeatAvailability(UUID eventId);
}
