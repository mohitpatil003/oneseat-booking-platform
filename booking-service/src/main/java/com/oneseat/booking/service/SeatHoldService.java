package com.oneseat.booking.service;

import com.oneseat.booking.dto.hold.CreateHoldRequest;
import com.oneseat.booking.dto.hold.HoldResponse;

import java.util.UUID;

public interface SeatHoldService {

    HoldResponse createHold(UUID eventId, String userId, CreateHoldRequest request);

    void releaseHold(String holdToken, String userId);
}
