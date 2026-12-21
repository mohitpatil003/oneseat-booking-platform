package com.oneseat.booking.service;

import com.oneseat.booking.dto.booking.BookingResponse;
import com.oneseat.booking.dto.booking.ConfirmBookingRequest;

public interface BookingConfirmationService {

    ConfirmationResult confirm(String userId, String idempotencyKey, ConfirmBookingRequest request);

    record ConfirmationResult(int httpStatus, BookingResponse booking) {
    }
}
