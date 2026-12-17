package com.vinda.vinda.model.dto.owner;

import lombok.*;

/**
 * Optional request body for POST /api/owner/billing/reactivate.
 *
 * discountCode: optional. If provided, validated + applied before creating the MP preapproval.
 *               Applied inside the same @Transactional — rolls back if MP fails.
 *               Blank/null = no discount.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ReactivateBillingRequestDTO {

    /** Optional discount code string (case-insensitive). */
    private String discountCode;
}
