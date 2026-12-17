package com.vinda.vinda.repository;

import com.vinda.vinda.model.entity.PaypalWebhookEventLog;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.Optional;

/**
 * CR-01 fix (2026-05-17): repository for PayPal webhook idempotency ledger.
 *
 * <p>The dedup contract relies on the UNIQUE(transmission_id) constraint at DB level —
 * save() of a duplicate raises {@link org.springframework.dao.DataIntegrityViolationException}
 * which the service layer catches to short-circuit processing.
 */
@Repository
public interface PaypalWebhookEventLogRepository extends JpaRepository<PaypalWebhookEventLog, Long> {

    /**
     * Lookup by transmissionId for forensic queries (NOT used in the hot dedup path —
     * dedup relies on the UNIQUE constraint, not on read-before-write which would be
     * vulnerable to TOCTOU race between two concurrent webhook retries).
     */
    Optional<PaypalWebhookEventLog> findByTransmissionId(String transmissionId);

    /**
     * Boolean shortcut for forensic queries — useful in tests where we want to assert
     * "yes, this row exists" without unwrapping Optional.
     */
    boolean existsByTransmissionId(String transmissionId);

    /**
     * Update processedAt timestamp by transmissionId. Used after successful event handling
     * so ops can join receivedAt vs processedAt to flag stuck events.
     */
    @Modifying
    @Query("UPDATE PaypalWebhookEventLog e SET e.processedAt = :now WHERE e.transmissionId = :transmissionId")
    int markProcessed(@Param("transmissionId") String transmissionId, @Param("now") LocalDateTime now);
}
