package com.oneseat.booking.service;

import com.oneseat.booking.dto.booking.BookingResponse;

import java.util.UUID;

public interface BookingQueryService {

    BookingResponse getBooking(String userId, UUID bookingId);
}
