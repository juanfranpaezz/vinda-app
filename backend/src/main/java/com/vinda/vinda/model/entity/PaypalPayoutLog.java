package com.vinda.vinda.model.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.Filter;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * CR-02 fix (2026-05-17): immutable audit trail of PayPal payouts (split + owner).
 *
 * <p>Before this entity, payout audit lived entirely in mutable Appointment fields
 * ({@code paypalPayoutProfessionalId}, {@code paypalCaptureId}). If the owner reassigned
 * {@code appointment.professional} post-cobro, the appointment ended up with two truths:
 * the field said "professional X cobró" but the assigned professional was Y. The dashboard
 * "Mis cobros" (Q4=A) would have to reconstruct the history via fragile joins; worse, the
 * historic truth was simply lost.
 *
 * <p>Each row represents ONE successful payout (= one webhook PAYMENT.CAPTURE.COMPLETED
 * that transitioned the appointment to APPROVED). The row is IMMUTABLE — never updated,
 * never deleted (manual archive after 5 years per AFIP retention, NOT scope of this fix).
 *
 * <p>{@code professionalId} stores the value of {@code Appointment.paypalPayoutProfessionalId}
 * at the moment of the webhook — so even if the appointment's assigned professional changes
 * later, this row preserves WHO ACTUALLY GOT THE MONEY. Owner-paid rows have null
 * professionalId (owner-deposit or owner-remaining-fallback).
 *
 * <p>Multi-tenant (R-04): yes, {@code companyId} is the tenant column. Snapshot from the
 * appointment at webhook receive time; never recomputed. The @Filter is applied so the
 * future dashboard endpoints automatically scope queries to the requesting tenant.
 */
@Entity
@Table(
        name = "paypal_payout_log",
        indexes = {
                // Multi-tenant lookup: dashboard "Mis cobros" filters by companyId first.
                @Index(name = "idx_paypal_payout_log_company", columnList = "company_id"),
                // Dashboard filter "Mis cobros DEL profesional X": dual-tenant + per-prof index.
                @Index(name = "idx_paypal_payout_log_company_professional",
                        columnList = "company_id,professional_id"),
                // Reverse lookup: forensic queries "qué payout pagó este turno?".
                @Index(name = "idx_paypal_payout_log_appointment", columnList = "appointment_id"),
                // Cleanup / archival cutoff queries.
                @Index(name = "idx_paypal_payout_log_processed_at", columnList = "processed_at")
        }
)
@Filter(name = "tenantFilter", condition = "company_id = :companyId")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class PaypalPayoutLog {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /**
     * Tenant column. Snapshot of {@code Appointment.company.id} at webhook time.
     * Multi-tenant filter (R-04) applies this column.
     */
    @Column(name = "company_id", nullable = false)
    private Long companyId;

    /**
     * The Appointment that triggered this payout. Snapshot — if the appointment is later
     * soft-deleted or rescheduled, this row preserves the historical link.
     */
    @Column(name = "appointment_id", nullable = false)
    private Long appointmentId;

    /**
     * The ProfessionalProfile who received the money, OR null if the owner received it.
     *
     * <p>Snapshot of {@code Appointment.paypalPayoutProfessionalId} at the moment the
     * webhook arrived. Even if the owner later reassigns the appointment's professional,
     * this field NEVER changes — it documents WHO ACTUALLY COBRÓ.
     *
     * <p>null = owner cobró (modes: OWNER_DEPOSIT or OWNER_REMAINING_FALLBACK).
     */
    @Column(name = "professional_id")
    private Long professionalId;

    /**
     * PayPal order id (the one that survived the createOrder → capture → webhook chain).
     * Useful for cross-reference with PayPal Developer Dashboard during disputes.
     */
    @Column(name = "paypal_order_id", nullable = false, length = 64)
    private String paypalOrderId;

    /**
     * PayPal capture id from the webhook resource. May differ from createOrder capture id
     * in race conditions; this row records the FINAL capture observed in webhook payload.
     */
    @Column(name = "capture_id", length = 64)
    private String captureId;

    /**
     * Amount captured. Currently always USD per Laura V1.0 (PP-T0 finding); column kept
     * decimal-typed for future multi-currency without migration. Null if extraction failed
     * (defense-in-depth — better partial log than no log).
     */
    @Column(name = "amount", precision = 19, scale = 2)
    private BigDecimal amount;

    /**
     * ISO 4217 currency code. Always "USD" for V1.0; column kept varchar(8) for future.
     */
    @Column(name = "currency", length = 8)
    private String currency;

    /**
     * PayPal account mode at payout time: "LIVE" or "SANDBOX". Snapshot of the credentials
     * mode used to capture this order — auditable for sandbox-vs-prod confusion incidents.
     */
    @Column(name = "mode", length = 16)
    private String mode;

    /**
     * Optional PAYPAL-TRANSMISSION-ID of the webhook that produced this log row. Lets ops
     * join this row against {@link PaypalWebhookEventLog} for full event lineage.
     */
    @Column(name = "transmission_id", length = 128)
    private String transmissionId;

    /**
     * Label classifying the payout path:
     * <ul>
     *   <li>{@code "OWNER_DEPOSIT"} — seña; modelo Laura always-to-owner.</li>
     *   <li>{@code "OWNER_REMAINING_FALLBACK"} — saldo restante but split didn't apply.</li>
     *   <li>{@code "PROFESSIONAL_SPLIT"} — saldo restante to the professional's account.</li>
     * </ul>
     * Used by dashboard "Mis cobros" to filter "show only my split payouts" vs "all payouts
     * I received including owner-pay-out events".
     */
    @Column(name = "payout_mode", length = 32)
    private String payoutMode;

    /**
     * Server time the payout was logged (= webhook APPROVED commit time). Drives ledger
     * sort order and ops dashboards. Immutable.
     */
    @CreationTimestamp
    @Column(name = "processed_at", nullable = false, updatable = false)
    private LocalDateTime processedAt;
}
