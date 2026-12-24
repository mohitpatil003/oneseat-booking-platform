package com.oneseat.booking.service.impl;

import com.oneseat.booking.dto.booking.BookingResponse;
import com.oneseat.booking.entity.Booking;
import com.oneseat.booking.exception.BookingOwnershipException;
import com.oneseat.booking.exception.InvalidHoldRequestException;
import com.oneseat.booking.exception.ResourceNotFoundException;
import com.oneseat.booking.repository.BookingRepository;
import com.oneseat.booking.repository.BookingSeatRepository;
import com.oneseat.booking.service.BookingQueryService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

@Service
public class BookingQueryServiceImpl implements BookingQueryService {

    private final BookingRepository bookingRepository;
    private final BookingSeatRepository bookingSeatRepository;

    public BookingQueryServiceImpl(
            BookingRepository bookingRepository,
            BookingSeatRepository bookingSeatRepository) {
        this.bookingRepository = bookingRepository;
        this.bookingSeatRepository = bookingSeatRepository;
    }

    @Override
    @Transactional(readOnly = true)
    public BookingResponse getBooking(String userId, UUID bookingId) {
        String normalizedUserId = normalizeUserId(userId);

        Booking booking = bookingRepository.findById(bookingId)
                .orElseThrow(() -> new ResourceNotFoundException("Booking was not found."));

        if (!booking.getUserId().equals(normalizedUserId)) {
            throw new BookingOwnershipException("The caller does not own this booking.");
        }

        var seatIds = bookingSeatRepository.findById_BookingIdOrderById_SeatIdAsc(bookingId).stream()
                .map(bookingSeat -> bookingSeat.getId().getSeatId())
                .toList();

        return new BookingResponse(
                booking.getId(),
                booking.getEventId(),
                booking.getUserId(),
                seatIds,
                booking.getAmountCents(),
                booking.getStatus(),
                booking.getCreatedAt());
    }

    private String normalizeUserId(String userId) {
        if (userId == null || userId.isBlank()) {
            throw new InvalidHoldRequestException("userId must not be blank.");
        }
        String normalized = userId.strip();
        if (normalized.length() > 255) {
            throw new InvalidHoldRequestException("userId must not exceed 255 characters.");
        }
        return normalized;
    }
}
