package com.vinda.vinda.model.enums;

/**
 * Type of discount applied by a DiscountCode.
 *
 * PERCENT: percentage off the plan price (e.g. 20 = 20% off). Max 100.
 * FIXED:   fixed ARS amount deducted from the plan price. Capped to plan price at apply-time
 *          so final amount is never negative.
 */
public enum DiscountType {
    PERCENT,
    FIXED
}
