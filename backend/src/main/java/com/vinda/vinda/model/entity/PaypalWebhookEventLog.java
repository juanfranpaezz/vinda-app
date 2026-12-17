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
 * CR-01 fix (2026-05-17): PayPal webhook idempotency ledger keyed by transmissionId.
 *
 * <p>PayPal retransmits webhooks up to 25 times across 3 days when our handler does NOT
 * respond with 2xx within 3 seconds. Without dedup, two concurrent retries (T+20ms) read
 * {@code paypalPaymentStatus=PENDING}, both attempt to write APPROVED, and the second
 * commit raises {@link org.hibernate.OptimisticLockException} → 500 → PayPal retry storm.
 * Worse race: {@code paypalCaptureId} gets overwritten with the duplicate's value while
 * the original capture id is lost.
 *
 * <p>Strategy: try-INSERT on the UNIQUE(transmission_id) column BEFORE invoking
 * processEventByType. If {@link org.springframework.dao.DataIntegrityViolationException}
 * fires (duplicate key), the handler returns 200 OK silently — the first request still
 * commits its mutation, the duplicate is a no-op.
 *
 * <p>Multi-tenant: kept intentionally tenant-less (similar to ProcessedWebhookEvent) because
 * dedup happens BEFORE resolving company. The transmissionId is globally unique per PayPal.
 *
 * <p>TTL: purge rows older than 30 days via the existing
 * {@link com.vinda.vinda.scheduler.ProcessedWebhookEventCleanupScheduler} cron pattern
 * (NOT scope of this fix — fresh table is small until prod load).
 *
 * <p>Cross-ref TODO in PaypalWebhookVerifier.java:34 ("Idempotency / replay: transmissionId
 * uniqueness check is NOT done here. ProcessedWebhookEvent dedup in PaypalPaymentServiceImpl
 * handles replay prevention.") — this entity implements that ProcessedWebhookEvent-equivalent
 * for PayPal specifically (MP uses ProcessedWebhookEvent, PayPal uses this one — separate
 * tables because the event id format differs).
 */
@Entity
@Table(
        name = "paypal_webhook_event_log",
        uniqueConstraints = {
                // Hard idempotency at DB level. Two PayPal retries with the same transmissionId
                // cannot coexist — second INSERT raises DataIntegrityViolationException, caught
                // by service layer to return 200 OK silent.
                @UniqueConstraint(
                        name = "uk_paypal_webhook_event_log_transmission_id",
                        columnNames = {"transmission_id"})
        },
        indexes = {
                // Cleanup scheduler will need to DELETE WHERE received_at < cutoff.
                @Index(name = "idx_paypal_webhook_event_log_received_at", columnList = "received_at"),
                // Reverse lookup: given an appointment, find all webhook events that touched it.
                // Useful for debugging "why didn't this appointment go APPROVED?".
                @Index(name = "idx_paypal_webhook_event_log_appointment", columnList = "appointment_id")
        }
)
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class PaypalWebhookEventLog {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /**
     * PAYPAL-TRANSMISSION-ID header — globally unique per PayPal across all retries
     * of the same webhook event. UNIQUE constraint enforces idempotency at DB level.
     */
    @Column(name = "transmission_id", nullable = false, length = 128)
    private String transmissionId;

    /**
     * PayPal event_type (e.g. "PAYMENT.CAPTURE.COMPLETED"). Stored for forensics —
     * lets ops query "all dedup hits for REFUNDED events" without parsing payload.
     */
    @Column(name = "event_type", nullable = false, length = 64)
    private String eventType;

    /**
     * The PayPal orderId resolved from the webhook payload at receive time. May be null
     * when payload structure doesn't include it (some legacy event shapes).
     */
    @Column(name = "paypal_order_id", length = 64)
    private String paypalOrderId;

    /**
     * The Appointment.id resolved from paypalOrderId at receive time. May be null if
     * the order is unknown to VINDA (e.g., webhook arrived BEFORE createOrder committed,
     * or for an order that doesn't belong to VINDA).
     */
    @Column(name = "appointment_id")
    private Long appointmentId;

    /**
     * Server time the webhook was received. Populated by Hibernate on insert.
     * Drives cleanup scheduler cutoff and ops dashboards.
     */
    @CreationTimestamp
    @Column(name = "received_at", nullable = false, updatable = false)
    private LocalDateTime receivedAt;

    /**
     * Set to non-null AFTER processEventByType completes successfully. Null indicates
     * the event was either rejected (sig invalid, merchant mismatch) or crashed during
     * processing — ops can investigate by joining receivedAt vs processedAt timestamps.
     */
    @Column(name = "processed_at")
    private LocalDateTime processedAt;
}
