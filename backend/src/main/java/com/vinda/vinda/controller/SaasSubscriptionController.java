package com.vinda.vinda.controller;

import com.vinda.vinda.config.SecurityRoles;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.model.enums.UserRole;
import com.vinda.vinda.repository.CompanyRepository;
import com.vinda.vinda.service.MpPreapprovalService;
import com.vinda.vinda.service.UserAccountService;
import com.vinda.vinda.service.UserCompanyContextService;
import com.vinda.vinda.utils.SecurityUtils;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * SaaS subscription billing endpoints for VINDA platform billing (NOT marketplace payments).
 *
 * VINDA charges companies for their own subscription plan via MP preapproval.
 * These endpoints are separate from /api/integrations/mercadopago (which handles
 * company-to-client payments via marketplace OAuth).
 *
 * Billing is dormant while vinda.billing.auto-charge.enabled=false (default).
 * Flag is flipped ON when CEO has monotributo + MP prod credentials (D2 2026-04-19).
 *
 * Security: companyId is NEVER accepted from the request body or query params.
 * It is always resolved from the authenticated JWT user to prevent IDOR (BV3-001/002, R-04).
 */
@Slf4j
@RestController
@RequestMapping("/api/saas/subscription")
@RequiredArgsConstructor
public class SaasSubscriptionController {

    private final MpPreapprovalService mpPreapprovalService;
    // R-04: These four dependencies are required to resolve companyId from JWT (not from request).
    // Mirrors the pattern in OwnerBillingController#resolveOwnerCompany — IDOR fix BV3-001/002.
    private final UserAccountService userAccountService;
    private final UserCompanyContextService userCompanyContextService;
    private final CompanyRepository companyRepository;
    private final SecurityUtils securityUtils;

    /**
     * Initiates MP card capture session for the authenticated owner's company.
     * Returns the MP URL where the owner enters their card details.
     * Card capture works regardless of the auto-charge feature flag.
     *
     * POST /api/saas/subscription/card-session
     * Auth: OWNER role required
     */
    @PostMapping("/card-session")
    @PreAuthorize(SecurityRoles.IS_OWNER)
    public ResponseEntity<Map<String, String>> createCardSession() {
        // R-04: companyId resolved from JWT, not request body — prevents IDOR (BV3-001).
        // Previously this method accepted companyId via @RequestBody Map, allowing any OWNER
        // to initiate a card session for a different company's account.
        Company company = resolveOwnerCompany();

        log.info("Owner requesting card capture session for company {}", company.getId());
        String mpUrl = mpPreapprovalService.createCardTokenSession(company.getId());

        return ResponseEntity.ok(Map.of("cardSessionUrl", mpUrl));
    }

    /**
     * Persists the card token returned by MP after the owner completes card capture.
     * Fetches card metadata (brand, last four) from MP and stores in Company entity.
     *
     * POST /api/saas/subscription/card-callback?mpToken=X
     * Auth: OWNER role required
     * Query params:
     *   mpToken — token returned by MP's card capture page redirect
     */
    @PostMapping("/card-callback")
    @PreAuthorize(SecurityRoles.IS_OWNER)
    public ResponseEntity<Map<String, String>> saveCardToken(
            @RequestParam String mpToken) {
        // R-04: companyId resolved from JWT, not @RequestParam — prevents IDOR (BV3-002).
        // Previously this method accepted companyId as a query param, allowing any OWNER
        // to save a card token against a different company's account.
        Company company = resolveOwnerCompany();

        log.info("Saving MP card token for company {}", company.getId());
        mpPreapprovalService.saveTokenFromMpCallback(company.getId(), mpToken);

        return ResponseEntity.ok(Map.of("message", "Tarjeta guardada correctamente."));
    }

    /**
     * Receives MP preapproval event webhooks for SaaS billing.
     *
     * PUBLIC endpoint — MP sends server-to-server, no JWT.
     * Security via HMAC-SHA256 (x-signature header) verified inside handleWebhook().
     * Fail-closed: if webhook secret is not configured, all webhooks are rejected.
     *
     * POST /api/saas/subscription/webhook
     */
    @PostMapping("/webhook")
    public ResponseEntity<Void> receiveWebhook(
            @RequestBody(required = false) String payload,
            @RequestHeader(value = "x-signature", required = false) String signatureHeader) {

        log.debug("MP SaaS billing webhook received");

        try {
            mpPreapprovalService.handleWebhook(payload, signatureHeader);
            return ResponseEntity.ok().build();
        } catch (SecurityException e) {
            // Signature invalid — return 401 to signal rejection without triggering MP retry loop.
            // MP does not retry on 4xx. Log already emitted in handleWebhook().
            return ResponseEntity.status(401).build();
        } catch (org.springframework.dao.DataAccessException e) {
            // PENTEST-B06: Transient DB failure (lock timeout, connection error, etc.).
            // Return 500 → MP retries the webhook → company status eventually transitions correctly.
            // Without this, failed ACTIVE→PAST_DUE transitions are lost when flag ON (billing V3 live).
            log.error("MP SaaS webhook handler DB error (will be retried by MP): {}", e.getMessage(), e);
            return ResponseEntity.status(500).build();
        } catch (Exception e) {
            // Permanent error (validation, business logic, entity not found).
            // Return 200 → MP does not retry → prevents infinite retry loops for non-transient issues.
            // We log the error but accept the webhook as "processed" (even if processing failed).
            log.error("MP SaaS billing webhook handler permanent error: {}", e.getMessage(), e);
            return ResponseEntity.ok().build();
        }
    }

    // ==================== PRIVATE HELPERS ====================

    /**
     * Resolves the Company owned by the authenticated JWT user.
     *
     * Pattern mirrors OwnerBillingController#resolveOwnerCompany exactly.
     * SecurityUtils → userId → UserAccount → getCompaniesByRole(OWNER).
     *
     * Throws EntityNotFoundException (404) if the user has no company — guards
     * against calling billing endpoints before complete-setup finishes.
     */
    private Company resolveOwnerCompany() {
        Long userId = securityUtils.getCurrentUserId();
        if (userId == null) {
            throw new com.vinda.vinda.exception.EntityNotFoundException("No authenticated user found");
        }
        UserAccount user = userAccountService.findById(userId);
        List<Company> companies = userCompanyContextService.getCompaniesByRole(user, UserRole.OWNER);
        if (companies.isEmpty()) {
            throw new com.vinda.vinda.exception.EntityNotFoundException(
                    "No se encontró empresa para el usuario autenticado");
        }
        // An owner has exactly one company (enforced by complete-setup unique check).
        return companies.get(0);
    }
}
