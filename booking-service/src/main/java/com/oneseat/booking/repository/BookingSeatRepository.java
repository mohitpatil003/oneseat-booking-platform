package com.oneseat.booking.repository;

import com.oneseat.booking.entity.BookingSeat;
import com.oneseat.booking.entity.BookingSeatId;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface BookingSeatRepository
        extends JpaRepository<BookingSeat, BookingSeatId> {

    List<BookingSeat> findByEventIdAndReleasedAtIsNull(UUID eventId);

    List<BookingSeat> findById_BookingIdOrderById_SeatIdAsc(UUID bookingId);
}
