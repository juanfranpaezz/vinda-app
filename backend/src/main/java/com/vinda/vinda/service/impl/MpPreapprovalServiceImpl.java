package com.vinda.vinda.service.impl;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.vinda.vinda.config.FeatureFlagConfig;
import com.vinda.vinda.exception.EntityNotFoundException;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.ProcessedWebhookEvent;
import com.vinda.vinda.model.entitlement.PlanPricing;
import com.vinda.vinda.model.enums.SubscriptionPlan;
import com.vinda.vinda.model.enums.SubscriptionStatus;
import com.vinda.vinda.repository.CompanyRepository;
import com.vinda.vinda.repository.ProcessedWebhookEventRepository;
import com.vinda.vinda.service.EmailNotificationService;
import com.vinda.vinda.service.MpPreapprovalService;
import com.vinda.vinda.service.mp.MpApiException;
import com.vinda.vinda.service.mp.MpCardTokenClient;
import com.vinda.vinda.service.mp.MpCardTokenInfo;
import com.vinda.vinda.service.mp.MpPreapprovalClient;
import com.vinda.vinda.service.mp.MpPreapprovalResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.util.UriComponentsBuilder;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.InvalidKeyException;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Optional;

/**
 * MpPreapprovalServiceImpl — SaaS billing via MP preapproval (auto-debit subscription).
 *
 * Architecture: VINDA is the merchant here (NOT marketplace). Companies pay VINDA for their
 * own subscription plan, using VINDA's MP access token (not their personal connected account).
 *
 * Billing is dormant until CEO activates: requires monotributo (legal invoicing) + MP prod
 * credentials. Feature flag vinda.billing.auto-charge.enabled gates createPreapproval() only;
 * card capture and webhook verification work regardless of flag state.
 *
 * B04 (2026-04-21): payment-first reactivation. Reactivate sets PENDING_PAYMENT + creates real
 * MP preapproval; webhook handler transitions PENDING_PAYMENT -> ACTIVE on authorized.
 * See arch plan §C.2 (state machine) and §C.4 (reactivation flow).
 *
 * Reference: https://www.mercadopago.com.ar/developers/en/docs/subscriptions/integration-configuration/subscriptions
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class MpPreapprovalServiceImpl implements MpPreapprovalService {

    // Source constant for ProcessedWebhookEvent dedup rows — keeps this table tenant-agnostic
    // while still distinguishing this webhook stream from any future provider.
    private static final String WEBHOOK_SOURCE_MP_PREAPPROVAL = "mp_preapproval";

    private final CompanyRepository companyRepository;
    private final FeatureFlagConfig featureFlagConfig;
    // B03 fix: server-side token validation client. Wraps GET /v1/card_tokens/{id} with
    // fail-closed semantics — see MpCardTokenClient + arch plan C.3.
    private final MpCardTokenClient mpCardTokenClient;
    // B04: MP preapproval POST client. Separate from MpCardTokenClient for single-responsibility.
    private final MpPreapprovalClient mpPreapprovalClient;
    // B04 adjustment #2 (benchmark): event-id dedup guard against MP webhook retries.
    private final ProcessedWebhookEventRepository processedWebhookEventRepository;
    // B04: owner notification on successful reactivation (PENDING_PAYMENT -> ACTIVE via webhook).
    private final EmailNotificationService emailNotificationService;
    private final ObjectMapper objectMapper;

    // VINDA's own MP access token — used for SaaS billing (NOT company marketplace tokens).
    // Distinct from mercadopago.client-secret (OAuth marketplace app secret).
    @Value("${mercadopago.vinda.access-token:}")
    private String vindaMpAccessToken;

    // Webhook secret for MP preapproval notifications — separate from marketplace webhook secret.
    @Value("${mercadopago.vinda.webhook-secret:}")
    private String vindaWebhookSecret;

    @Value("${vinda.public-web-base-url:https://vinda.app}")
    private String publicWebBaseUrl;

    // ==================== Card Capture ====================

    @Override
    public String createCardTokenSession(Long companyId) {
        // Validate company exists before redirecting owner to MP card capture UI.
        // We do not load the full entity — just confirm it exists.
        if (!companyRepository.existsById(companyId)) {
            throw new EntityNotFoundException("Empresa", companyId);
        }

        // MP card tokenization flow: redirect owner to MP's hosted card capture page.
        // MP returns the card token to our callback URL as a query param.
        // This is a static URL pattern — MP does not have a "create session" API for this flow;
        // instead, we embed the public key and callback in the URL.
        //
        // Note: when vindaMpAccessToken is empty (env not configured yet), this still returns
        // a valid-looking URL — the owner will get an MP error page. That is acceptable:
        // card capture is blocked by an empty access token at the MP end, not a 500 from us.
        // No companyId in callback URL — info leak BV3-003. Backend resolves company from
        // JWT on callback; MP only needs to know where to redirect with the mp_token.
        String callbackUrl = publicWebBaseUrl + "/owner/billing/card-callback";

        return UriComponentsBuilder
                .fromUriString("https://www.mercadopago.com.ar/card-holdername/")
                .queryParam("callback_url", callbackUrl)
                .build()
                .toUriString();
    }

    @Override
    @Transactional
    public void saveTokenFromMpCallback(Long companyId, String mpToken) {
        Company company = companyRepository.findById(companyId)
                .orElseThrow(() -> new EntityNotFoundException("Empresa", companyId));

        if (mpToken == null || mpToken.isBlank()) {
            log.warn("saveTokenFromMpCallback called with blank token for company {}", companyId);
            throw new IllegalArgumentException("El token de tarjeta no puede estar vacío.");
        }

        // B03 fix (fail-closed): we MUST NOT persist a client-supplied string as
        // paymentMethodToken without round-tripping to MP. Before this change, any
        // non-blank value from the callback URL was saved as-is, and the reactivation
        // flow (B04) trusted the mere presence of that value. Chain: garbage token ->
        // hasCard=true -> ACTIVE without payment. See arch plan §A.1 + §B.3.
        if (vindaMpAccessToken == null || vindaMpAccessToken.isBlank()) {
            // No access token -> we cannot validate. Refuse rather than persisting unverified
            // data. This is stricter than the pre-B03 behaviour (which logged a warning and
            // saved anyway). Dev environments without MP creds will see a 500 here — that is
            // the correct outcome: the only caller is an OWNER-authenticated endpoint that is
            // only invoked after MP's own card capture UI, so this path is not reachable in
            // normal flow without prod MP credentials configured.
            log.error("MERCADOPAGO_VINDA_ACCESS_TOKEN not configured — refusing to persist unverified card token for company {}",
                    companyId);
            throw new IllegalStateException(
                    "El acceso a MercadoPago de VINDA no está configurado. Contactar soporte.");
        }

        Optional<MpCardTokenInfo> validated;
        try {
            validated = mpCardTokenClient.fetch(mpToken, vindaMpAccessToken);
        } catch (MpApiException e) {
            // MP is unreachable / 5xx / malformed response. Fail-closed per arch plan C.1 #5 —
            // leave company state unchanged and surface a retryable error to the owner.
            log.error("MP card_tokens API call failed for company {}: {}", companyId, e.getMessage());
            throw new IllegalStateException(
                    "No se pudo validar la tarjeta con MercadoPago. Intentá nuevamente en unos minutos.", e);
        }

        if (validated.isEmpty()) {
            // MP returned 4xx — token is invalid, expired, or never existed. Reject.
            // Do NOT clear company.paymentMethodToken here: this is a create-time validation,
            // and any existing token was separately validated when it was saved.
            log.warn("MP rejected card token as invalid for company {} — not persisting", companyId);
            throw new IllegalArgumentException("Token de tarjeta inválido. Volvé a ingresar los datos.");
        }

        MpCardTokenInfo info = validated.get();
        company.setPaymentMethodToken(mpToken);
        if (info.paymentMethodId() != null) {
            company.setPaymentMethodBrand(info.paymentMethodId());
        }
        if (info.lastFourDigits() != null) {
            company.setPaymentMethodLastFour(info.lastFourDigits());
        }

        companyRepository.save(company);
        log.info("MP card token validated and saved for company {} (brand={}, lastFour={}, status={})",
                companyId, info.paymentMethodId(), info.lastFourDigits(), info.status());
    }

    // ==================== Preapproval ====================

    @Override
    @Transactional
    public String createPreapproval(Long companyId) {
        // Legacy signature — retained for backward compatibility. B04 uses the 3-arg overload
        // below. This path is kept as a thin delegation so existing callers don't break.
        if (!featureFlagConfig.isAutoChargeEnabled()) {
            log.info("MP auto-charge flag OFF — preapproval skipped for company {}", companyId);
            return null;
        }
        Company company = companyRepository.findById(companyId)
                .orElseThrow(() -> new EntityNotFoundException("Empresa", companyId));
        String token = company.getPaymentMethodToken();
        if (token == null || token.isBlank()) {
            throw new IllegalStateException("La empresa no tiene tarjeta cargada.");
        }
        // Auto-generate an idempotency key when caller does not supply one — less safe than the
        // 3-arg overload (caller should provide a deterministic key tied to their attempt).
        String autoKey = "company-" + companyId + "-legacy-" + System.currentTimeMillis();
        MpPreapprovalResponse resp = createPreapproval(companyId, token, autoKey);
        return resp == null ? null : resp.initPoint();
    }

    @Override
    @Transactional
    public MpPreapprovalResponse createPreapproval(Long companyId, String cardTokenId, String idempotencyKey) {
        // Early-return when flag=false — architecture complete but billing dormant until
        // CEO activa monotributo + MP prod creds (D2 2026-04-19).
        if (!featureFlagConfig.isAutoChargeEnabled()) {
            log.info("MP auto-charge flag OFF — preapproval skipped for company {}", companyId);
            return null;
        }

        if (cardTokenId == null || cardTokenId.isBlank()) {
            throw new IllegalArgumentException("cardTokenId requerido.");
        }
        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            // Required so MP server-side dedup works — otherwise two clicks = two preapprovals.
            throw new IllegalArgumentException("idempotencyKey requerido.");
        }

        Company company = companyRepository.findById(companyId)
                .orElseThrow(() -> new EntityNotFoundException("Empresa", companyId));

        if (vindaMpAccessToken == null || vindaMpAccessToken.isBlank()) {
            log.error("createPreapproval called but MERCADOPAGO_VINDA_ACCESS_TOKEN is not configured. Company: {}", companyId);
            throw new IllegalStateException(
                    "El acceso a MercadoPago de VINDA no está configurado. Contactar soporte.");
        }

        String payerEmail = resolvePayerEmail(company);
        if (payerEmail == null || payerEmail.isBlank()) {
            // Owner email is mandatory on MP /preapproval — MP rejects the request otherwise.
            throw new IllegalStateException("La empresa no tiene email de owner para facturación.");
        }

        SubscriptionPlan plan = company.getSubscriptionPlan();
        if (plan == null) {
            throw new IllegalStateException("La empresa no tiene plan asignado.");
        }
        // HIGH-5 (D6 sec 3.2 fix 2026-04-28): delegar a PlanPricing (single source of truth).
        // Esto adicionalmente habilita cobro anual cuando company.billingCycle == ANNUAL.
        BigDecimal amount = PlanPricing.forPlan(plan).totalForCycle(company.getBillingCycle());
        String reason = "Suscripción VINDA — Plan " + plan.name();
        String backUrl = publicWebBaseUrl + "/owner/billing";
        String externalRef = "company-" + companyId;

        try {
            MpPreapprovalResponse resp = mpPreapprovalClient.create(
                    cardTokenId,
                    payerEmail,
                    reason,
                    amount,
                    backUrl,
                    externalRef,
                    idempotencyKey,
                    vindaMpAccessToken);

            // Persist mpPreapprovalId so webhooks can reverse-lookup the company. We do NOT
            // mutate subscriptionStatus here — the caller (reactivate endpoint) owns that
            // transition inside its own @Transactional + row lock (arch plan §C.4).
            company.setMpPreapprovalId(resp.id());
            companyRepository.save(company);

            log.info("MP preapproval created for company {} (mpPreapprovalId={}, status={})",
                    companyId, resp.id(), resp.status());
            return resp;

        } catch (MpApiException e) {
            log.error("MP preapproval API call failed for company {}: {}", companyId, e.getMessage());
            // Wrap as IllegalStateException so controller layer maps to 502/503 — caller decides
            // whether to retry or mark card as needing re-capture.
            throw new IllegalStateException(
                    "No se pudo crear la suscripción con MercadoPago. Intentá nuevamente en unos minutos.", e);
        }
    }

    private String resolvePayerEmail(Company company) {
        // Owner email is the billing payer. Company itself has no email field — the owner's
        // UserAccount is the single source of truth (matches TrialExpiryScheduler pattern).
        if (company.getOwner() != null && company.getOwner().getEmail() != null
                && !company.getOwner().getEmail().isBlank()) {
            return company.getOwner().getEmail();
        }
        return null;
    }


    // ==================== Webhook ====================

    @Override
    @Transactional
    public void handleWebhook(String payload, String signatureHeader) {
        // V3-14: feature-flag gate prevents leaked webhook secret from activating companies
        // when billing OFF. Return 200 (not 4xx) so MP does not enter retry storm on known-disabled path.
        if (!featureFlagConfig.isAutoChargeEnabled()) {
            log.warn("webhook received with flag OFF — ignoring. payload length={}",
                    payload != null ? payload.length() : 0);
            return;
        }

        // Verify HMAC signature before processing any webhook payload.
        // MP sends x-signature: "ts=TIMESTAMP,v1=HASH" — same format as marketplace webhooks.
        // Fail-closed: if secret is not configured, reject all webhooks (SEC-05 pattern).
        if (vindaWebhookSecret == null || vindaWebhookSecret.isBlank()) {
            log.warn("MERCADOPAGO_VINDA_WEBHOOK_SECRET not configured — rejecting SaaS billing webhook. " +
                     "Configure env var to enable MP preapproval notifications.");
            throw new IllegalStateException("Webhook secret de facturación no configurado.");
        }

        if (!verifySignature(payload, signatureHeader)) {
            log.warn("MP SaaS billing webhook signature verification failed. Possible forgery attempt.");
            throw new SecurityException("Firma de webhook inválida.");
        }

        log.info("MP SaaS billing webhook received and verified. Payload length: {}",
                payload != null ? payload.length() : 0);

        // Parse webhook envelope. MP sends: { id: <eventId>, type: "subscription_preapproval",
        // action: "authorized" | "cancelled" | "rejected" | "payment.created" | ...,
        // data: { id: <preapprovalId> } }.
        JsonNode root;
        try {
            root = objectMapper.readTree(payload == null ? "{}" : payload);
        } catch (Exception e) {
            // Malformed JSON from MP is not expected. Log and ACK (return normally) — if we
            // throw, MP retries; retrying a malformed payload won't help.
            log.warn("MP SaaS billing webhook payload not JSON: {}", e.getMessage());
            return;
        }

        String eventId = textOrNull(root, "id");
        String action = textOrNull(root, "action");
        String type = textOrNull(root, "type");
        String preapprovalId = root.path("data").path("id").isMissingNode()
                ? null : root.path("data").path("id").asText(null);

        if (eventId == null || eventId.isBlank()) {
            // Without an event id we cannot dedup. Log but ACK — otherwise MP retries forever.
            log.warn("MP SaaS billing webhook missing 'id' — cannot dedup, acking anyway.");
            return;
        }

        // B04 adjustment #2: idempotency guard against MP retries. Same eventId arriving twice
        // => no-op on the second call. Dedup happens BEFORE company resolution because the
        // event itself may not map to a company (e.g., unknown preapprovalId).
        if (processedWebhookEventRepository.existsByEventIdAndSource(eventId, WEBHOOK_SOURCE_MP_PREAPPROVAL)) {
            log.info("MP SaaS billing webhook eventId {} already processed — skipping (dedup).", eventId);
            return;
        }

        if (preapprovalId == null || preapprovalId.isBlank()) {
            // Preapproval id missing => cannot route to a company. Record the dedup row so MP
            // retries of the same event don't keep us busy.
            log.warn("MP SaaS billing webhook eventId {} has no data.id — recording dedup and returning.", eventId);
            recordProcessed(eventId);
            return;
        }

        Optional<Company> companyOpt = companyRepository.findByMpPreapprovalId(preapprovalId);
        if (companyOpt.isEmpty()) {
            // Preapproval id unknown to us — may be for a different environment (sandbox vs prod)
            // or a stale row. Record dedup and ACK.
            log.warn("MP SaaS billing webhook references unknown preapprovalId {} (eventId={}). Recording dedup.",
                    preapprovalId, eventId);
            recordProcessed(eventId);
            return;
        }

        // B04 adjustment #3: pessimistic row-level lock. Serialises this webhook handler with
        // any concurrent /reactivate call or another in-flight webhook for the same company.
        Company company = companyRepository.findByIdForUpdate(companyOpt.get().getId())
                .orElseThrow(() -> new IllegalStateException(
                        "Company disappeared between findByMpPreapprovalId and findByIdForUpdate"));

        routeAction(company, action, preapprovalId, eventId, type);
        recordProcessed(eventId);
    }

    private void routeAction(Company company, String action, String preapprovalId, String eventId, String type) {
        // MP sends a small set of actions on preapproval events. We map to our state machine;
        // unknown actions are logged + dedup'd so retries don't re-fire.
        String normalised = action == null ? "" : action.toLowerCase();

        switch (normalised) {
            case "authorized" -> {
                // MP confirmed the preapproval — owner's card was charged (or mandate accepted).
                // Only PENDING_PAYMENT -> ACTIVE is allowed. Any other current status is a NO-OP.
                SubscriptionStatus current = company.getSubscriptionStatus();

                // V3-14: MP is not source of truth — PENDING_PAYMENT invariant enforced app-side.
                // If company is already ACTIVE (webhook retry) or in any other state, ignore.
                // Prior code transitioned "anyway" on unexpected state — that creates an unauthorised
                // activation vector if an attacker triggers an authorized webhook for a SUSPENDED company.
                if (current == SubscriptionStatus.ACTIVE) {
                    log.info("MP preapproval {} authorized but company {} already ACTIVE — no-op (retry guard).",
                            preapprovalId, company.getId());
                    return;
                }
                if (current != SubscriptionStatus.PENDING_PAYMENT) {
                    log.warn("received authorized for non-PENDING company companyId={} current={} preapprovalId={} — NO transition (V3-14 invariant).",
                            company.getId(), current, preapprovalId);
                    return;
                }

                // V3-01: verify preapproval.transaction_amount matches plan price — blocks amount tampering.
                // Fetch from MP to confirm what was actually charged matches what VINDA expects.
                if (vindaMpAccessToken != null && !vindaMpAccessToken.isBlank()) {
                    try {
                        java.util.Optional<BigDecimal> mpAmountOpt =
                                mpPreapprovalClient.fetchTransactionAmount(preapprovalId, vindaMpAccessToken);
                        if (mpAmountOpt.isPresent()) {
                            BigDecimal mpAmount = mpAmountOpt.get();
                            // HIGH-5: delegar a PlanPricing para amount-tamper check también.
                            BigDecimal expectedAmount = PlanPricing.forPlan(company.getSubscriptionPlan()).totalForCycle(company.getBillingCycle());
                            if (mpAmount.compareTo(expectedAmount) != 0) {
                                log.warn("amount tamper suspected companyId={} mp_amount={} expected={} preapprovalId={} — NO transition, pending operational review (V3-01).",
                                        company.getId(), mpAmount, expectedAmount, preapprovalId);
                                // Intentionally keep PENDING_PAYMENT — operator must investigate.
                                return;
                            }
                        } else {
                            // MP could not confirm amount (404 or blank): refuse to activate silently.
                            log.warn("V3-01: MP amount unverifiable for preapprovalId={} companyId={} — NO transition.",
                                    preapprovalId, company.getId());
                            return;
                        }
                    } catch (MpApiException e) {
                        // MP 5xx / timeout during amount check — fail-closed. Do not activate.
                        log.warn("V3-01: MP amount fetch failed for preapprovalId={} companyId={}: {} — NO transition.",
                                preapprovalId, company.getId(), e.getMessage());
                        return;
                    }
                } else {
                    // Access token not configured: amount cannot be verified. Fail-closed (V3-01).
                    log.warn("V3-01: vindaMpAccessToken not set — cannot verify amount for preapprovalId={} companyId={} — NO transition.",
                            preapprovalId, company.getId());
                    return;
                }

                company.setSubscriptionStatus(SubscriptionStatus.ACTIVE);
                company.setPendingReactivationAt(null);
                companyRepository.save(company);
                log.info("Company {} transitioned to ACTIVE via MP preapproval {} (eventId={}).",
                        company.getId(), preapprovalId, eventId);
                // Fire-and-forget — EmailNotificationService swallows its own exceptions so a
                // mail outage never rolls back the payment transition.
                emailNotificationService.sendSubscriptionActivated(company);
            }
            case "cancelled", "rejected" -> {
                // MP refused or cancelled the preapproval (bad card, insufficient funds, owner
                // cancelled in MP UI). Revert to CANCELLED so the reactivate endpoint is unlocked
                // and the owner can retry with a new card.
                company.setSubscriptionStatus(SubscriptionStatus.CANCELLED);
                company.setPendingReactivationAt(null);
                companyRepository.save(company);
                log.warn("Company {} MP preapproval {} {} — reverted to CANCELLED (eventId={}).",
                        company.getId(), preapprovalId, normalised, eventId);
            }
            case "payment.created", "updated" -> {
                // Informational — MP notifies on every debit. No state change; the preapproval
                // itself did not change status. Log for audit.
                log.info("MP preapproval {} event '{}' (type={}) for company {} — no state change.",
                        preapprovalId, normalised, type, company.getId());
            }
            default -> {
                log.info("MP preapproval {} unknown action '{}' (type={}) for company {} — ignoring.",
                        preapprovalId, action, type, company.getId());
            }
        }
    }

    private void recordProcessed(String eventId) {
        // Persist a dedup row so MP retries of the same event are short-circuited. Done AFTER
        // routing so a failure in routing leaves no dedup row and MP will retry.
        try {
            processedWebhookEventRepository.save(
                    ProcessedWebhookEvent.builder()
                            .eventId(eventId)
                            .source(WEBHOOK_SOURCE_MP_PREAPPROVAL)
                            .build());
        } catch (Exception e) {
            // Unique-constraint violation means another thread raced and already recorded it —
            // that's the happy case for dedup. Any other exception: log and continue.
            log.warn("Could not record ProcessedWebhookEvent for eventId {}: {}", eventId, e.getMessage());
        }
    }

    private static String textOrNull(JsonNode node, String field) {
        JsonNode value = node.path(field);
        if (value.isMissingNode() || value.isNull()) return null;
        String text = value.asText();
        return text.isBlank() ? null : text;
    }

    // ==================== Private: HMAC verification ====================

    /**
     * Verifies x-signature header against the payload using VINDA's own webhook secret.
     * Uses constant-time comparison to prevent timing attacks (R-19).
     *
     * x-signature format: "ts=TIMESTAMP,v1=HASH"
     * Manifest: "id:{paymentId};request-id:{requestId};ts:{ts};" (subset fields present)
     * For preapproval webhooks, we hash the raw payload body directly.
     */
    private boolean verifySignature(String payload, String signatureHeader) {
        if (signatureHeader == null || signatureHeader.isBlank()) {
            log.warn("MP SaaS billing webhook missing x-signature header");
            return false;
        }

        String timestamp = extractField(signatureHeader, "ts");
        String v1Hash = extractField(signatureHeader, "v1");

        if (timestamp == null || v1Hash == null) {
            log.warn("MP SaaS billing webhook x-signature malformed: {}", signatureHeader);
            return false;
        }

        // Replay-attack protection: reject webhooks older than 5 minutes (MP M-03 pattern).
        if (!isTimestampWithinWindow(timestamp)) {
            log.warn("MP SaaS billing webhook rejected: timestamp {} is outside the 5-minute replay window", timestamp);
            return false;
        }

        try {
            // For preapproval webhooks, MP signs: "ts:{timestamp};{payload}"
            // This differs slightly from payment webhooks (id:...;request-id:...;ts:...;).
            // Using payload-based manifest here as preapproval events don't always have a payment ID.
            String manifest = "ts:" + timestamp + ";" + (payload != null ? payload : "");
            String computed = computeHmacSha256(manifest, vindaWebhookSecret);
            // MessageDigest.isEqual: constant-time byte comparison — prevents timing attacks (R-19)
            return java.security.MessageDigest.isEqual(
                    computed.getBytes(StandardCharsets.UTF_8),
                    v1Hash.getBytes(StandardCharsets.UTF_8));
        } catch (NoSuchAlgorithmException | InvalidKeyException e) {
            log.error("MP SaaS billing webhook HMAC computation error: {}", e.getMessage(), e);
            return false;
        }
    }

    private boolean isTimestampWithinWindow(String timestamp) {
        try {
            long tsSeconds = Long.parseLong(timestamp);
            long nowSeconds = System.currentTimeMillis() / 1000L;
            return Math.abs(nowSeconds - tsSeconds) <= 300; // 5 minutes
        } catch (NumberFormatException e) {
            return false;
        }
    }

    private String extractField(String header, String fieldName) {
        for (String part : header.split(",")) {
            String trimmed = part.trim();
            if (trimmed.startsWith(fieldName + "=")) {
                return trimmed.substring(fieldName.length() + 1);
            }
        }
        return null;
    }

    private String computeHmacSha256(String message, String key)
            throws NoSuchAlgorithmException, InvalidKeyException {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(key.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        byte[] hash = mac.doFinal(message.getBytes(StandardCharsets.UTF_8));
        return HexFormat.of().formatHex(hash);
    }
}
