package com.oneseat.booking.controller;

import com.oneseat.booking.dto.booking.BookingResponse;
import com.oneseat.booking.dto.booking.ConfirmBookingRequest;
import com.oneseat.booking.service.BookingConfirmationService;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class BookingController {

    private final BookingConfirmationService bookingConfirmationService;

    public BookingController(BookingConfirmationService bookingConfirmationService) {
        this.bookingConfirmationService = bookingConfirmationService;
    }

    @PostMapping("/bookings/confirm")
    public ResponseEntity<BookingResponse> confirmBooking(
            @RequestHeader("userId") String userId,
            @RequestHeader("Idempotency-Key") String idempotencyKey,
            @Valid @RequestBody ConfirmBookingRequest request) {
        BookingConfirmationService.ConfirmationResult result =
                bookingConfirmationService.confirm(userId, idempotencyKey, request);
        return ResponseEntity.status(result.httpStatus()).body(result.booking());
    }
}
