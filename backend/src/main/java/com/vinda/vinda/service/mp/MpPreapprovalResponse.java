package com.vinda.vinda.service.mp;

/**
 * Immutable response from MP POST /preapproval.
 *
 * Only the fields VINDA persists or branches on are captured:
 *   id              -> MP-side preapproval identifier; stored as Company.mpPreapprovalId.
 *   status          -> "pending" (normal path — wait for webhook) or "authorized" (MP
 *                      sometimes authorises synchronously when card + holder are pre-validated).
 *   initPoint       -> URL for owner redirection if MP requires a user step (3DS / holder
 *                      confirmation). Nullable — unused in V1 (card_token_id flow is non-3DS
 *                      in AR for the tested card range, benchmark R5 gate still pending).
 *
 * Cardholder name, email, plan JSON etc. are intentionally NOT captured — they are not needed
 * downstream and storing them broadens PII surface area.
 */
public record MpPreapprovalResponse(
        String id,
        String status,
        String initPoint
) {
    /**
     * Canonical "already active" check — MP may flip to authorized synchronously
     * for low-risk cards, in which case the reactivate endpoint can skip PENDING_PAYMENT.
     */
    public boolean isAuthorized() {
        return "authorized".equalsIgnoreCase(status);
    }
}
