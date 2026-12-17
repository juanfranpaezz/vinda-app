package com.vinda.vinda.service.mp;

/**
 * Immutable card-token metadata returned by MP's GET /v1/card_tokens/{id}.
 *
 * Only the display-safe fields are captured here — no PAN, no CVV, no full
 * card number. What is returned is safe to persist (brand + last four digits)
 * and to surface to the owner in the billing UI ("Visa •••• 4242").
 *
 * Fields map directly to MP response JSON:
 *   id                -> id
 *   firstSixDigits    -> first_six_digits
 *   lastFourDigits    -> last_four_digits
 *   status            -> status (e.g. "active", "cancelled")
 *   paymentMethodId   -> payment_method.id (e.g. "visa", "master", "amex")
 *
 * We deliberately do NOT capture cardholder name, expiry, or BIN range — those
 * are not needed for VINDA's billing display and broaden PCI scope unnecessarily.
 */
public record MpCardTokenInfo(
        String id,
        String firstSixDigits,
        String lastFourDigits,
        String status,
        String paymentMethodId
) {
}
