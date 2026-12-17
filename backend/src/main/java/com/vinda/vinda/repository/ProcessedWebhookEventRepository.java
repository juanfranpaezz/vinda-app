package com.vinda.vinda.repository;

import com.vinda.vinda.model.entity.ProcessedWebhookEvent;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;

/**
 * Repository for {@link ProcessedWebhookEvent} — webhook idempotency ledger.
 *
 * Tenant-less by design: see {@link ProcessedWebhookEvent} javadoc. R-04 multi-tenant
 * filtering is not applicable to this table — rows are keyed by MP-side event identifiers
 * before any company lookup.
 */
@Repository
public interface ProcessedWebhookEventRepository extends JpaRepository<ProcessedWebhookEvent, Long> {

    /**
     * Fast idempotency check before doing webhook work. MUST be called inside a transaction
     * that also inserts the row if the event is new, otherwise two concurrent webhook workers
     * could both see {@code false} and both process the same event.
     */
    boolean existsByEventIdAndSource(String eventId, String source);

    /**
     * Cleanup: delete events older than the given cutoff. Bulk DELETE (not load-then-delete)
     * to keep the scheduler cheap even with a year of history.
     *
     * @param cutoff events with {@code processedAt} strictly before this instant are removed.
     * @return number of rows deleted
     */
    @Modifying
    @Query("DELETE FROM ProcessedWebhookEvent e WHERE e.processedAt < :cutoff")
    int deleteByProcessedAtBefore(@Param("cutoff") LocalDateTime cutoff);
}
