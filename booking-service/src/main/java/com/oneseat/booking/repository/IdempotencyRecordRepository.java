package com.oneseat.booking.repository;

import com.oneseat.booking.entity.IdempotencyRecord;
import com.oneseat.booking.entity.IdempotencyRecordId;
import org.springframework.data.jpa.repository.JpaRepository;

public interface IdempotencyRecordRepository
        extends JpaRepository<IdempotencyRecord, IdempotencyRecordId> {
}