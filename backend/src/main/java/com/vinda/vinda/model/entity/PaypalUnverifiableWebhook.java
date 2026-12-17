package com.vinda.vinda.model.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Lob;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.Filter;

import java.time.LocalDateTime;

/**
 * CR-04 fix (2026-05-17): persistent record of webhooks that COULD NOT be verified.
 *
 * <p>Before this entity, when a webhook arrived for an appointment whose paypalPayoutProfessionalId
 * pointed to a professional whose PayPal credentials had been disconnected (between createOrder
 * and the webhook arrival), the {@code resolveWebhookVerifyContext} helper returned null and
 * the webhook was discarded silently. Cement: see test LF-7-W08:1047 ("fail-closed discards").
 *
 * <p>The bug: the customer's money DID transfer to the professional's PayPal account (the order
 * lived there), but the appointment NEVER transitioned to APPROVED because we couldn't verify
 * the webhook. The customer paid, the professional received, but VINDA's appointment shows
 * PENDING forever. No alert, no recovery path.
 *
 * <p>Fix flow (in PaypalPaymentServiceImpl):
 * <ol>
 *   <li>resolveWebhookVerifyContext returns null because of missing credentials.</li>
 *   <li>BEFORE discarding the webhook, persist a row in this table with the full raw payload.</li>
 *   <li>Async notify owner via NotificationService: "Tenés un pago en limbo — reconectá PayPal
 *       del profesional X" (notification dispatch is best-effort; row persistence is the
 *       authoritative recovery hook).</li>
 *   <li>Future job (NOT in this fix scope) reads {@code ownerNotifiedAt IS NOT NULL AND reprocessedAt IS NULL}
 *       rows, attempts re-verification (owner reconnected → credentials valid again) and applies
 *       the state transition retroactively.</li>
 * </ol>
 *
 * <p>Multi-tenant (R-04): {@code companyId} is the tenant column. Owner panel will surface
 * these rows so the owner can act (reconnect PayPal). The owner cannot view another company's
 * unverifiable rows.
 */
@Entity
@Table(
        name = "paypal_unverifiable_webhook",
        indexes = {
                @Index(name = "idx_paypal_unverifiable_company", columnList = "company_id"),
                @Index(name = "idx_paypal_unverifiable_appointment", columnList = "appointment_id"),
                @Index(name = "idx_paypal_unverifiable_professional", columnList = "professional_id"),
                // For the reconciliation job: filter "rows not yet reprocessed".
                @Index(name = "idx_paypal_unverifiable_received_at", columnList = "received_at")
        }
)
@Filter(name = "tenantFilter", condition = "company_id = :companyId")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class PaypalUnverifiableWebhook {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /**
     * Tenant column. Snapshot of {@code Appointment.company.id} at receive time.
     */
    @Column(name = "company_id", nullable = false)
    private Long companyId;

    /**
     * The Appointment that should have transitioned to APPROVED.
     */
    @Column(name = "appointment_id", nullable = false)
    private Long appointmentId;

    /**
     * The professional we couldn't verify against (typically disconnected mid-flow).
     * NOT null on the "split path"; null only if owner-credentials-missing edge case.
     */
    @Column(name = "professional_id")
    private Long professionalId;

    /**
     * PAYPAL-TRANSMISSION-ID of the unverifiable webhook. Lets ops correlate with PayPal
     * Developer Dashboard "Recent webhook deliveries" view.
     */
    @Column(name = "transmission_id", length = 128)
    private String transmissionId;

    /**
     * PayPal event_type ("PAYMENT.CAPTURE.COMPLETED", "PAYMENT.CAPTURE.REFUNDED", etc.).
     * Helps the reconciliation job pick "real" payouts vs informational events.
     */
    @Column(name = "event_type", length = 64)
    private String eventType;

    /**
     * Raw JSON body — preserved verbatim so the reconciliation job can re-verify against
     * PayPal's verify endpoint once credentials are restored. {@code @Lob} maps to MEDIUMTEXT
     * in MySQL (~16MB cap, comfortable for PayPal payloads which top out ~10KB).
     */
    @Lob
    @Column(name = "raw_body", columnDefinition = "MEDIUMTEXT")
    private String rawBody;

    /**
     * Why we couldn't verify, human-readable. Examples:
     * <ul>
     *   <li>"professional credentials missing — disconnected post-createOrder"</li>
     *   <li>"professional not found in DB"</li>
     *   <li>"owner credentials missing (no-split path)"</li>
     * </ul>
     */
    @Column(name = "reason", length = 256)
    private String reason;

    /**
     * Server time of receipt.
     */
    @CreationTimestamp
    @Column(name = "received_at", nullable = false, updatable = false)
    private LocalDateTime receivedAt;

    /**
     * Set when the async notification to the owner is dispatched (best-effort; the row
     * is the authoritative recovery hook, the notification is the UX surface). Null until
     * dispatched; failed dispatches leave it null so the next batch retries.
     */
    @Column(name = "owner_notified_at")
    private LocalDateTime ownerNotifiedAt;

    /**
     * Set when the row is successfully reprocessed by the future reconciliation job
     * (NOT scope of this fix). Null until reprocessed.
     */
    @Column(name = "reprocessed_at")
    private LocalDateTime reprocessedAt;
}
