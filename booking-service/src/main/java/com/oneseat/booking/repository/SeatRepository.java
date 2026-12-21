package com.oneseat.booking.repository;

import com.oneseat.booking.entity.Seat;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

public interface SeatRepository extends JpaRepository<Seat, UUID> {
    List<Seat> findByEventId(UUID eventId);

    List<Seat> findByEventIdAndIdIn(UUID eventId, Collection<UUID> ids);
}