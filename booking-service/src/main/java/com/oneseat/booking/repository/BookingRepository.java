package com.oneseat.booking.repository;

import com.oneseat.booking.entity.Booking;
import com.oneseat.booking.entity.BookingStatus;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface BookingRepository extends JpaRepository<Booking, UUID> {
    List<Booking> findByEventIdAndStatus(UUID eventId, BookingStatus status);
}