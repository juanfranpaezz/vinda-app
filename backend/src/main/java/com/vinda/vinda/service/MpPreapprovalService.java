package com.vinda.vinda.service;

import com.vinda.vinda.service.mp.MpPreapprovalResponse;

/**
 * SaaS subscription billing service — VINDA charges companies for their own subscription.
 *
 * Architecture note: This is DIFFERENT from MercadoPagoPaymentService (marketplace model,
 * where companies charge their own clients). Here, VINDA is the merchant and companies
 * are the payers. Uses VINDA's own MP account, NOT the companies' connected MP accounts.
 *
 * Billing dormant until CEO activates: monotributo required for legal invoicing + MP prod
 * creds (D2 2026-04-19). Feature flag vinda.billing.auto-charge.enabled gates the charge step.
 */
public interface MpPreapprovalService {

    /**
     * Opens MercadoPago's card tokenization UI for the company owner.
     * Returns the MP URL where the owner enters their card — we receive back a tokenized reference.
     * This method works regardless of the feature flag — capturing the card details is always safe.
     *
     * @param companyId the company whose owner is adding their payment card
     * @return MP URL for card capture UI
     */
    String createCardTokenSession(Long companyId);

    /**
     * Called after MP redirects back with the card token.
     * Fetches card brand + last four digits from MP, persists in Company for display purposes.
     * Does NOT store the full card — only the token reference.
     *
     * @param companyId the company the token belongs to
     * @param mpToken   the token returned by MP's card capture flow
     */
    void saveTokenFromMpCallback(Long companyId, String mpToken);

    /**
     * Creates an MP preapproval (auto-debit subscription) for the company's SaaS plan.
     *
     * GUARDED: returns null immediately if feature flag vinda.billing.auto-charge.enabled=false.
     * This allows the architecture to be complete and testable while billing stays dormant
     * until CEO has monotributo + MP prod credentials ready (D2 2026-04-19).
     *
     * @param companyId the company to create the preapproval for
     * @return MP preapproval URL, or null when feature flag is OFF
     */
    String createPreapproval(Long companyId);

    /**
     * B04 (2026-04-21): create an MP preapproval with an explicit card token + idempotency key.
     *
     * Why new overload: payment-first reactivation (arch plan §C.4) needs to pass a
     * deterministic idempotency key derived from the reactivation attempt, NOT auto-derive
     * one from company state. Without caller-provided key, two near-simultaneous clicks
     * produce two MP preapprovals.
     *
     * GUARDED: returns null immediately if feature flag is OFF (same as overload above).
     *
     * Side effect: on success, persists {@code mpPreapprovalId} on the company (for webhook
     * reverse-lookup) but does NOT transition subscriptionStatus — the caller controls that
     * transition inside its own @Transactional so the DB row lock covers both writes.
     *
     * @param companyId      the company to create the preapproval for
     * @param cardTokenId    MP card token (already validated server-side per B03)
     * @param idempotencyKey caller-owned key, e.g. {@code company-{id}-reactivate-{epoch}}
     * @return MP response (id, status, initPoint) or null when feature flag is OFF
     */
    MpPreapprovalResponse createPreapproval(Long companyId, String cardTokenId, String idempotencyKey);

    /**
     * Verifies HMAC-SHA256 signature on incoming MP webhook, then routes to internal handler.
     * Follows the same MP signature format as the marketplace webhook:
     * x-signature header: "ts=TIMESTAMP,v1=HASH"
     *
     * @param payload         raw request body string (needed for HMAC computation)
     * @param signatureHeader value of x-signature header from MP
     */
    void handleWebhook(String payload, String signatureHeader);
}
