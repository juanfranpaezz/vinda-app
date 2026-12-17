package com.vinda.vinda.model.enums;

/**
 * Lifecycle status of an online payment (e.g. MercadoPago Checkout Pro).
 *
 * Distinct from {@link ManualPaymentMethod} (which tracks cash/card recorded by owner).
 * This tracks payments processed through a payment gateway.
 */
public enum OnlinePaymentStatus {
    /** Payment preference created; client has not yet paid. */
    PENDING,

    /** Payment confirmed by the gateway webhook. */
    APPROVED,

    /** Payment expired (client did not pay within the expiry window). D7: 30 min. */
    EXPIRED,

    /** Payment was refunded to the client. */
    REFUNDED,

    /** Payment was rejected by the gateway (insufficient funds, card declined, etc.). */
    REJECTED,

    /** MP C-02: Payment is being reviewed by MercadoPago (fraud prevention, etc.). */
    IN_PROCESS,

    /**
     * MP C-02: Payment is under mediation (client opened a dispute).
     * Owner should be notified — may indicate a fraud or service issue.
     */
    IN_MEDIATION,

    /**
     * MP C-02: Payment was charged back (credit card chargeback).
     * Critical — funds may be recovered from the seller. Owner must be notified urgently.
     */
    CHARGED_BACK
}
