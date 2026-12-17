package com.vinda.vinda.model.dto.owner;

import com.vinda.vinda.model.enums.SubscriptionPlan;
import com.vinda.vinda.model.enums.SubscriptionStatus;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * Response DTO for POST /api/owner/billing/reactivate.
 *
 * Two distinct shapes depending on whether the reactivation completed immediately or
 * requires the owner to add a payment card first:
 *
 * Immediate reactivation (flag ON + card on file):
 *   action = "reactivated", redirectPath = null, status = ACTIVE
 *
 * Card capture required (flag OFF, or flag ON but no card on file):
 *   action = "card_capture_required", redirectPath = "/owner/billing/card", status = unchanged
 *
 * Using a single DTO rather than two separate response types keeps the frontend client
 * simple — it branches on the action field without needing type discrimination.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ReactivateBillingResponseDTO {

    /**
     * "reactivated" — subscription is now ACTIVE (charge was TODO-deferred or manual).
     * "card_capture_required" — owner must navigate to redirectPath to add a card first.
     */
    private String action;

    /**
     * Frontend route to navigate to when action = "card_capture_required".
     * Null when action = "reactivated".
     */
    private String redirectPath;

    /**
     * Current subscription status after this operation.
     * Populated for both action variants so the UI can update its display without
     * a second GET /status call.
     */
    private SubscriptionStatus status;

    /** Current plan, included so the UI can show plan info alongside status. */
    private SubscriptionPlan plan;

    /** Human-readable message for the UI to display as a toast or modal copy. */
    private String message;

    /** Timestamp when reactivation occurred. Null when action = "card_capture_required". */
    private LocalDateTime reactivatedAt;
}
