package com.vinda.vinda.model.dto.discount;

import lombok.*;

import java.math.BigDecimal;

/**
 * Response from the owner-facing discount code validation endpoint.
 *
 * If applied=true: finalAmount and discountAmount are set.
 * If applied=false: reason explains why the code was rejected.
 * Used by the billing wizard to show adjusted pricing before submission.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class DiscountValidationResponseDTO {

    private boolean applied;

    /** ARS price after discount. Set when applied=true. */
    private BigDecimal finalAmount;

    /** ARS amount subtracted from the plan price. Set when applied=true. */
    private BigDecimal discountAmount;

    /** Original plan price before discount. Always set. */
    private BigDecimal originalAmount;

    /** Human-readable reason (Spanish) when applied=false. */
    private String reason;

    /** The code that was validated (normalized upper-case). */
    private String code;
}
