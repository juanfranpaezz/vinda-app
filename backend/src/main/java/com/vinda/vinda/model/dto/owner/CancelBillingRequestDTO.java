package com.vinda.vinda.model.dto.owner;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Optional request body for POST /api/owner/billing/cancel.
 *
 * The reason field is optional — the owner can cancel without providing context.
 * Captured here for future churn-analysis dashboards (product analytics post-launch).
 * Entire body is optional at the HTTP level (controller uses @RequestBody(required=false)).
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class CancelBillingRequestDTO {

    /**
     * Free-text reason the owner is cancelling. Optional.
     * Max 500 chars — no @Size here to avoid rejecting the request; truncation on persist if needed.
     */
    private String reason;
}
