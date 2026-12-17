package com.vinda.vinda.model.dto.owner;

import com.vinda.vinda.model.enums.SubscriptionPlan;
import com.vinda.vinda.model.enums.SubscriptionStatus;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * Response DTO for GET /api/owner/billing/status.
 *
 * Powers the /owner/billing page (Fase H) and the SetupComplete trial countdown (Fase G).
 * Fields are intentionally flat (no nested payment object) to minimize frontend mapping cost.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class BillingStatusResponseDTO {

    /** Active subscription tier for this company (ESENCIAL/ASISTENTE/SECRETARIA/OFICINA). */
    private SubscriptionPlan plan;

    /** Current lifecycle state of the subscription. */
    private SubscriptionStatus status;

    /** ISO-8601 datetime when the 30-day trial ends. Null for pre-Fase-A companies. */
    private LocalDateTime trialEndsAt;

    /**
     * Days remaining in trial. Null when status != TRIAL.
     * If the trial is already expired (day 31+), returns 0, NOT a negative value —
     * scheduler may not have run yet; showing negative would confuse the UI.
     */
    private Integer daysRemainingInTrial;

    /** Timestamp when the owner completed the onboarding wizard and the subscription started. */
    private LocalDateTime subscriptionStartedAt;

    /**
     * Card brand for display ("visa", "master", "amex").
     * Null if no card on file.
     * Combined with paymentMethodLastFour for "Visa •••• 4242" UI pattern.
     */
    private String paymentMethodBrand;

    /**
     * Last four digits of saved card. Null if no card on file.
     */
    private String paymentMethodLastFour;
}
