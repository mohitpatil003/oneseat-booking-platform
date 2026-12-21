package com.oneseat.booking.repository;

import com.oneseat.booking.entity.IdempotencyRecord;
import com.oneseat.booking.entity.IdempotencyRecordId;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface IdempotencyRecordRepository
        extends JpaRepository<IdempotencyRecord, IdempotencyRecordId> {

    @Modifying
    @Query(value = """
            INSERT INTO idempotency_records
                (user_id, endpoint, idempotency_key, request_hash, response_status, response_body, created_at)
            VALUES
                (:userId, :endpoint, :idempotencyKey, :requestHash, NULL, NULL, CURRENT_TIMESTAMP)
            ON CONFLICT (user_id, endpoint, idempotency_key) DO NOTHING
            """, nativeQuery = true)
    int insertIfAbsent(
            @Param("userId") String userId,
            @Param("endpoint") String endpoint,
            @Param("idempotencyKey") String idempotencyKey,
            @Param("requestHash") String requestHash);

    @Query(value = """
            SELECT *
            FROM idempotency_records
            WHERE user_id = :userId
              AND endpoint = :endpoint
              AND idempotency_key = :idempotencyKey
            FOR UPDATE
            """, nativeQuery = true)
    Optional<IdempotencyRecord> findForUpdate(
            @Param("userId") String userId,
            @Param("endpoint") String endpoint,
            @Param("idempotencyKey") String idempotencyKey);
}
