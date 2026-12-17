package com.vinda.vinda.model.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.CreationTimestamp;

import java.time.LocalDateTime;

/**
 * Webhook idempotency ledger (B04 adjustment #2, 2026-04-21 — benchmark §B.3 M1 / §C R3).
 *
 * Stores the event-id (MP's {@code id} field inside the notification payload or {@code data.id})
 * of every webhook successfully processed, so that duplicate deliveries from MP retries are
 * no-op'd before they re-trigger emails / double-activate companies.
 *
 * Why a full entity (vs Redis / in-memory set):
 *  1. Survives backend restart — MP retries on 2xx delays, 5xx for hours.
 *  2. VINDA already uses MySQL for all persistence — no Redis dependency in prod.
 *  3. Unique constraint on event_id gives the dedup guarantee at DB level, not app level.
 *
 * TTL: {@link com.vinda.vinda.scheduler.ProcessedWebhookEventCleanupScheduler} prunes rows
 * older than 30 days daily. MP does not retry beyond that window, so older rows are dead weight.
 *
 * Table is intentionally tenant-less: MP webhooks are keyed by MP-side identifiers and dedup
 * happens BEFORE we resolve which company the event applies to. R-04 does not apply here
 * because this ledger is internal platform infra, not tenant data.
 */
@Entity
@Table(
        name = "processed_webhook_events",
        uniqueConstraints = {
                // Hard idempotency: two rows with the same (event_id, source) cannot coexist.
                // Source in the key prevents collision if two providers ever use the same event id.
                @UniqueConstraint(
                        name = "uk_processed_webhook_events_event_id_source",
                        columnNames = {"event_id", "source"})
        },
        indexes = {
                // Cleanup scheduler deletes WHERE processed_at < cutoff — index speeds this up.
                @Index(name = "idx_processed_webhook_events_processed_at", columnList = "processed_at")
        }
)
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ProcessedWebhookEvent {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /**
     * MP event identifier. Taken from {@code payload.id} (notification id) when present,
     * else from {@code payload.data.id} (resource id) as fallback. Non-null, non-blank.
     */
    @Column(name = "event_id", nullable = false, length = 128)
    private String eventId;

    /**
     * Origin of the event — "mp_preapproval", "mp_payment", future providers.
     * Kept in the unique key so cross-provider id collisions are impossible.
     */
    @Column(name = "source", nullable = false, length = 32)
    private String source;

    /**
     * Server time when the webhook was successfully processed. Populated by Hibernate on insert;
     * used by the cleanup scheduler to prune rows older than the TTL window.
     */
    @CreationTimestamp
    @Column(name = "processed_at", nullable = false, updatable = false)
    private LocalDateTime processedAt;
}
