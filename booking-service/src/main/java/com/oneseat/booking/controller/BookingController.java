package com.oneseat.booking.controller;

import com.oneseat.booking.dto.booking.BookingResponse;
import com.oneseat.booking.dto.booking.ConfirmBookingRequest;
import com.oneseat.booking.service.BookingConfirmationService;
import com.oneseat.booking.service.BookingQueryService;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
public class BookingController {

    private final BookingConfirmationService bookingConfirmationService;
    private final BookingQueryService bookingQueryService;

    public BookingController(
            BookingConfirmationService bookingConfirmationService,
            BookingQueryService bookingQueryService) {
        this.bookingConfirmationService = bookingConfirmationService;
        this.bookingQueryService = bookingQueryService;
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

    @GetMapping("/bookings/{bookingId}")
    public ResponseEntity<BookingResponse> getBooking(
            @PathVariable UUID bookingId,
            @RequestHeader("userId") String userId) {
        return ResponseEntity.ok(bookingQueryService.getBooking(userId, bookingId));
    }

}
