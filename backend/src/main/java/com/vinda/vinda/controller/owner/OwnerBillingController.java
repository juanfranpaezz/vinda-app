package com.vinda.vinda.controller.owner;

import com.vinda.vinda.config.FeatureFlagConfig;
import com.vinda.vinda.config.SecurityRoles;
import com.vinda.vinda.model.dto.owner.BillingStatusResponseDTO;
import com.vinda.vinda.model.dto.owner.CancelBillingRequestDTO;
import com.vinda.vinda.model.dto.owner.ChangePlanRequestDTO;
import com.vinda.vinda.model.dto.owner.ReactivateBillingResponseDTO;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.model.enums.SubscriptionStatus;
import com.vinda.vinda.model.enums.UserRole;
import com.vinda.vinda.repository.CompanyRepository;
import com.vinda.vinda.service.MpPreapprovalService;
import com.vinda.vinda.service.UserAccountService;
import com.vinda.vinda.service.UserCompanyContextService;
import com.vinda.vinda.service.mp.MpPreapprovalResponse;
import com.vinda.vinda.utils.SecurityUtils;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import com.vinda.vinda.utils.TimezoneUtils;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/**
 * Billing self-service endpoints for company owners.
 *
 * Stub introduced in Fase B (2026-04-19). Extended in Fase E (2026-04-19) with
 * change-plan, cancel, and reactivate endpoints.
 *
 * Auth: all endpoints require OWNER role. Company is resolved from the JWT user's
 * ownership — no companyId path param to avoid IDOR (a user could supply someone
 * else's companyId). Pattern matches OwnerStatsController minus the path param (R-04).
 */
@RestController
@RequestMapping("/api/owner/billing")
@RequiredArgsConstructor
@Slf4j
@PreAuthorize(SecurityRoles.IS_OWNER_OR_SUPERVISOR)
public class OwnerBillingController {

    private final UserAccountService userAccountService;
    private final UserCompanyContextService userCompanyContextService;
    private final CompanyRepository companyRepository;
    private final SecurityUtils securityUtils;
    private final FeatureFlagConfig featureFlagConfig;
    // B04 (2026-04-21): MP preapproval creation on reactivate (payment-first flow).
    private final MpPreapprovalService mpPreapprovalService;

    /**
     * Statuses from which an owner CAN reactivate their subscription.
     * TRIAL and ACTIVE are excluded — there's nothing to reactivate when already running.
     * PAST_DUE is excluded — that state requires an automatic retry, not manual reactivation.
     * PENDING_PAYMENT is excluded — a reactivation attempt is already in-flight; the second
     * call returns the same PENDING response (idempotency guard below).
     */
    private static final Set<SubscriptionStatus> REACTIVATABLE_STATUSES =
            EnumSet.of(SubscriptionStatus.SUSPENDED, SubscriptionStatus.CANCELLED);

    /**
     * Returns the current billing status for the authenticated owner's company.
     *
     * Endpoint is intentionally company-less in the URL path (no {companyId}) because
     * an owner has exactly one company — resolving from JWT prevents cross-tenant IDOR
     * without requiring the frontend to know the companyId at billing time (R-04).
     *
     * @return BillingStatusResponseDTO with plan, status, trial countdown, and card info
     */
    @GetMapping("/status")
    public ResponseEntity<BillingStatusResponseDTO> getBillingStatus() {
        Company company = resolveOwnerCompany();

        // daysRemainingInTrial: only meaningful when status=TRIAL.
        // If trialEndsAt is in the past (scheduler hasn't run yet on day 31), return 0
        // instead of a negative value — negative days would confuse the UI countdown.
        Integer daysRemaining = null;
        if (company.getSubscriptionStatus() == SubscriptionStatus.TRIAL && company.getTrialEndsAt() != null) {
            // AR single-market V1: use AR timezone, VPS runs UTC (R-16 code-comments.md)
            long days = ChronoUnit.DAYS.between(TimezoneUtils.nowDateTimeFallback(), company.getTrialEndsAt());
            daysRemaining = (int) Math.max(0, days);
        }

        BillingStatusResponseDTO dto = BillingStatusResponseDTO.builder()
                .plan(company.getSubscriptionPlan())
                .status(company.getSubscriptionStatus())
                .trialEndsAt(company.getTrialEndsAt())
                .daysRemainingInTrial(daysRemaining)
                .subscriptionStartedAt(company.getSubscriptionStartedAt())
                .paymentMethodBrand(company.getPaymentMethodBrand())
                .paymentMethodLastFour(company.getPaymentMethodLastFour())
                .build();

        return ResponseEntity.ok(dto);
    }

    /**
     * Removes the saved card on file for the authenticated owner's company.
     *
     * Sets paymentMethodToken, paymentMethodBrand, and paymentMethodLastFour to null.
     * The company subscription remains active — removing the card does not cancel.
     * When vinda.billing.auto-charge.enabled=true and the next charge cycle runs,
     * the owner will need to add a card again to avoid suspension (Fase C behaviour).
     *
     * @return 204 No Content on success
     */
    @DeleteMapping("/payment-method")
    public ResponseEntity<Void> removePaymentMethod() {
        Company company = resolveOwnerCompany();

        log.info("Owner company {} removing saved payment method", company.getId());

        // Nullify all three card fields atomically — partial state (e.g. token null but brand set)
        // would cause confusing UI showing "Visa •••• 4242" with no actual charge capability.
        company.setPaymentMethodToken(null);
        company.setPaymentMethodBrand(null);
        company.setPaymentMethodLastFour(null);
        companyRepository.save(company);

        return ResponseEntity.noContent().build();
    }

    // ==================== FASE E: SELF-SERVICE BILLING ENDPOINTS ====================

    /**
     * Requests a plan change for the authenticated owner's company.
     *
     * MVP behaviour (V1): always returns 501 NOT_IMPLEMENTED.
     * Automated plan-change with proration requires MP preapproval amendment — deferred to V1.1.
     * Returning 501 (not 200 with a pending-flag) keeps the Company entity clean: no
     * `pendingPlanChange` column needed, no scheduler to flush it. Manual support handles edge cases.
     *
     * When implemented in V1.1: feature flag vinda.billing.auto-charge.enabled must be ON
     * so that the proration amount can be charged immediately via MpPreapprovalService.
     *
     * @param body contains targetPlan — validated @NotNull
     * @return 501 always in V1 (descriptive message guides owner to contact support)
     */
    @PostMapping("/change-plan")
    public ResponseEntity<Void> changePlan(@Valid @RequestBody ChangePlanRequestDTO body) {
        // Resolve company from JWT to enforce OWNER + single-tenant scope (R-04).
        // We validate the company exists even though we reject the request — this ensures
        // the 501 is not confused with a 404 from a missing company.
        resolveOwnerCompany();

        // Intentional 501: plan-change automation requires proration + MP preapproval amendment
        // (Fase C). Available in V1.1 once CEO has monotributo + MP prod creds (D2 2026-04-19).
        throw new ResponseStatusException(
                HttpStatus.NOT_IMPLEMENTED,
                "Cambio de plan disponible en V1.1. Contactá soporte para cambios manuales.");
    }

    /**
     * Cancels the subscription for the authenticated owner's company.
     *
     * Sets subscriptionStatus=CANCELLED. The owner retains full access until trialEndsAt
     * (or end of paid period). On day 31+ a suspension scheduler will transition to SUSPENDED.
     *
     * Idempotency: cancelling an already-CANCELLED subscription is a no-op (returns updated DTO).
     * This avoids 409-conflicts when the owner clicks Cancel twice due to network latency.
     *
     * @param body optional cancel reason for churn analytics
     * @return updated BillingStatusResponseDTO reflecting CANCELLED status
     */
    @PostMapping("/cancel")
    public ResponseEntity<BillingStatusResponseDTO> cancel(
            @RequestBody(required = false) CancelBillingRequestDTO body) {

        Company company = resolveOwnerCompany();

        // PENTEST-B09 (2026-04-21): idempotency guard. Without this, double-click / two-tab races
        // would recompute periodEnd on each call, extending the cancellation window. If already
        // CANCELLED, return current state unchanged — matches javadoc claim of idempotency.
        if (company.getSubscriptionStatus() == SubscriptionStatus.CANCELLED) {
            log.info("Owner company {} cancel() called but already CANCELLED — no-op (idempotent)",
                    company.getId());
            Integer daysRemainingIdem = null;
            if (company.getTrialEndsAt() != null) {
                long days = ChronoUnit.DAYS.between(TimezoneUtils.nowDateTimeFallback(), company.getTrialEndsAt());
                daysRemainingIdem = (int) Math.max(0, days);
            }
            return ResponseEntity.ok(BillingStatusResponseDTO.builder()
                    .plan(company.getSubscriptionPlan())
                    .status(company.getSubscriptionStatus())
                    .trialEndsAt(company.getTrialEndsAt())
                    .daysRemainingInTrial(daysRemainingIdem)
                    .subscriptionStartedAt(company.getSubscriptionStartedAt())
                    .paymentMethodBrand(company.getPaymentMethodBrand())
                    .paymentMethodLastFour(company.getPaymentMethodLastFour())
                    .build());
        }

        // B11 (PENTEST-A1 LOW, CWE-532): user-typed reason may contain PII/credentials —
        // log verbatim only at DEBUG level. INFO level records presence + length metadata
        // for churn analytics without leaking user input into production log aggregators.
        if (body != null && body.getReason() != null && !body.getReason().isBlank()) {
            log.info("Owner company {} cancelling subscription (reason provided, {} chars)",
                    company.getId(), body.getReason().length());
            log.debug("Owner company {} cancel reason verbatim: {}", company.getId(), body.getReason());
        } else {
            log.info("Owner company {} cancelling subscription (no reason provided)", company.getId());
        }

        company.setSubscriptionStatus(SubscriptionStatus.CANCELLED);

        // Set periodEnd so CancelledExpiryScheduler knows when to transition to SUSPENDED.
        // Billing cycle = 30 days from subscriptionStartedAt.
        // If subscriptionStartedAt is null (legacy/trial-only company), fall back to now + 30d
        // so the company still gets a grace window before suspension.
        LocalDateTime periodEnd;
        if (company.getSubscriptionStartedAt() != null) {
            // Calculate remaining days in current billing cycle (subscriptionStartedAt anchors the cycle).
            // ChronoUnit.DAYS mod 30 gives days elapsed in the current month-cycle.
            long daysElapsed = ChronoUnit.DAYS.between(company.getSubscriptionStartedAt(),
                    TimezoneUtils.nowDateTimeFallback());
            long daysInCurrentCycle = daysElapsed % 30;
            long daysUntilCycleEnd = 30 - daysInCurrentCycle;
            periodEnd = TimezoneUtils.nowDateTimeFallback().plusDays(daysUntilCycleEnd);
        } else {
            // Legacy / trial-only: grant 30-day window from cancellation date as safe default.
            periodEnd = TimezoneUtils.nowDateTimeFallback().plusDays(30);
        }
        company.setSubscriptionPeriodEnd(periodEnd);
        log.info("Owner company {} CANCELLED — subscriptionPeriodEnd set to {}", company.getId(), periodEnd);

        companyRepository.save(company);

        // Rebuild the same shape as GET /status so the frontend doesn't need a second call.
        Integer daysRemaining = null;
        if (company.getTrialEndsAt() != null) {
            // AR single-market V1: use AR timezone, VPS runs UTC (R-16 code-comments.md)
            long days = ChronoUnit.DAYS.between(TimezoneUtils.nowDateTimeFallback(), company.getTrialEndsAt());
            daysRemaining = (int) Math.max(0, days);
        }

        BillingStatusResponseDTO dto = BillingStatusResponseDTO.builder()
                .plan(company.getSubscriptionPlan())
                .status(company.getSubscriptionStatus())
                .trialEndsAt(company.getTrialEndsAt())
                .daysRemainingInTrial(daysRemaining)
                .subscriptionStartedAt(company.getSubscriptionStartedAt())
                .paymentMethodBrand(company.getPaymentMethodBrand())
                .paymentMethodLastFour(company.getPaymentMethodLastFour())
                .build();

        return ResponseEntity.ok(dto);
    }

    /**
     * Reactivates a SUSPENDED, CANCELLED, or in-flight PENDING_PAYMENT subscription.
     *
     * B04 (2026-04-21): payment-first flow. Previously, flag-ON + hasCard flipped the
     * subscription to ACTIVE without actually charging the card — PENTEST-B04 HIGH. Now:
     *
     *   Flag ON + card present (SUSPENDED/CANCELLED source):
     *     Sets status=PENDING_PAYMENT + pendingReactivationAt=now, calls
     *     MpPreapprovalService.createPreapproval() which POSTs to MP and persists
     *     mpPreapprovalId. Final transition PENDING_PAYMENT -> ACTIVE happens when the MP
     *     webhook confirms action=authorized. Returns action="payment_initiated".
     *
     *   Flag ON + card present (PENDING_PAYMENT source, idempotency):
     *     Double-click / retry case — returns the same PENDING response without creating a
     *     second preapproval. MP also dedups server-side via X-Idempotency-Key (24h window),
     *     but we short-circuit here to avoid the HTTP round-trip.
     *
     *   Flag OFF OR no card:
     *     Preserved unchanged from V1 — returns action="card_capture_required"
     *     with redirectPath="/owner/billing/card". No state mutation.
     *
     * Concurrency: @Transactional + {@code findByIdForUpdate} on Company serialises
     * concurrent /reactivate calls and MP webhook mutations for the same company
     * (benchmark adjustment #3, R6/G6).
     *
     * @return ReactivateBillingResponseDTO with action + optional redirectPath
     */
    @PostMapping("/reactivate")
    @Transactional
    public ResponseEntity<ReactivateBillingResponseDTO> reactivate() {
        Company owned = resolveOwnerCompany();

        // Re-fetch under PESSIMISTIC_WRITE inside the transaction. Two-click race window
        // between resolveOwnerCompany() and the status check below is ~10-50ms without this
        // lock — large enough at human cadence to produce duplicate preapprovals.
        Company company = companyRepository.findByIdForUpdate(owned.getId())
                .orElseThrow(() -> new com.vinda.vinda.exception.EntityNotFoundException(
                        "No se encontró empresa para el usuario autenticado"));

        boolean flagOn = featureFlagConfig.isAutoChargeEnabled();
        boolean hasCard = company.getPaymentMethodToken() != null
                && !company.getPaymentMethodToken().isBlank();

        // B04 idempotency guard: second click while MP POST /preapproval is in flight or
        // awaiting webhook. Return the same PENDING response without creating a new preapproval.
        // Placed BEFORE the REACTIVATABLE_STATUSES check because PENDING_PAYMENT is intentionally
        // excluded from REACTIVATABLE_STATUSES (not a terminal source state).
        if (company.getSubscriptionStatus() == SubscriptionStatus.PENDING_PAYMENT) {
            log.info("Owner company {} reactivate called while PENDING_PAYMENT — returning same response (idempotent)",
                    company.getId());
            return ResponseEntity.ok(ReactivateBillingResponseDTO.builder()
                    .action("payment_initiated")
                    .redirectPath(null)
                    .status(SubscriptionStatus.PENDING_PAYMENT)
                    .plan(company.getSubscriptionPlan())
                    .message("Ya estamos procesando el pago. Te avisamos por email cuando se confirme.")
                    .reactivatedAt(company.getPendingReactivationAt())
                    .build());
        }

        // Guard: only SUSPENDED/CANCELLED allow reactivation — prevents owners from accidentally
        // "reactivating" a healthy TRIAL or ACTIVE subscription and resetting their start date.
        if (!REACTIVATABLE_STATUSES.contains(company.getSubscriptionStatus())) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "La suscripción no puede reactivarse desde el estado '"
                            + company.getSubscriptionStatus()
                            + "'. Solo se puede reactivar desde SUSPENDED o CANCELLED.");
        }

        if (flagOn && hasCard) {
            // B04 payment-first: do NOT flip to ACTIVE here. Set PENDING_PAYMENT, call MP,
            // let webhook transition to ACTIVE on authorized. If MP rejects synchronously,
            // the MpApiException propagates as 500 and the transaction rolls back —
            // company stays in the original SUSPENDED/CANCELLED state.
            // AR single-market V1: use AR timezone, VPS runs UTC (R-16 code-comments.md)
            LocalDateTime now = TimezoneUtils.nowDateTimeFallback();
            company.setSubscriptionStatus(SubscriptionStatus.PENDING_PAYMENT);
            company.setPendingReactivationAt(now);
            // PENTEST-B07: do NOT reset subscriptionStartedAt on reactivate (anti-loop guard).
            if (company.getSubscriptionStartedAt() == null) {
                company.setSubscriptionStartedAt(now);
            }
            companyRepository.save(company);

            // Idempotency key derived from pendingReactivationAt: same attempt = same key,
            // MP server-side dedups within 24h. Retries after 24h get a new key (new attempt).
            String idempotencyKey = "company-" + company.getId() + "-reactivate-"
                    + now.toEpochSecond(ZoneOffset.UTC);

            try {
                MpPreapprovalResponse resp = mpPreapprovalService.createPreapproval(
                        company.getId(), company.getPaymentMethodToken(), idempotencyKey);

                if (resp == null) {
                    // Flag flipped between our check and service call — revert to safe state.
                    // Should not happen in normal flow (flag is read from Spring @Value).
                    log.warn("MpPreapprovalService returned null for company {} despite flag=ON — reverting",
                            company.getId());
                    throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                            "Servicio de facturación no disponible. Intentá en unos minutos.");
                }

                log.info("Owner company {} PENDING_PAYMENT — MP preapproval {} created (status={})",
                        company.getId(), resp.id(), resp.status());

                // MP may authorize synchronously for low-risk cards. In that case the webhook
                // path also runs — with the row lock serialising the two, the later one sees
                // ACTIVE and no-ops. Response to the owner still says "payment_initiated"
                // because the webhook path owns the final email and state flip.
                return ResponseEntity.ok(ReactivateBillingResponseDTO.builder()
                        .action("payment_initiated")
                        .redirectPath(null)
                        .status(SubscriptionStatus.PENDING_PAYMENT)
                        .plan(company.getSubscriptionPlan())
                        .message("Estamos procesando tu pago con MercadoPago. Te avisamos por email cuando se confirme.")
                        .reactivatedAt(now)
                        .build());

            } catch (ResponseStatusException e) {
                throw e;
            } catch (IllegalStateException e) {
                // MP API failure wrapped by MpPreapprovalServiceImpl. Surface as 503 so the
                // owner UI can show a retry affordance. Transaction rolls back — company
                // stays in its pre-reactivate state.
                log.error("Reactivate failed for company {} due to MP API: {}", company.getId(), e.getMessage());
                throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                        "No pudimos procesar el pago con MercadoPago. Intentá nuevamente en unos minutos.", e);
            }
        }

        // Flag OFF or no card: preserved unchanged from V1 — card capture flow.
        // No state mutation. Owner navigates to card-capture and re-triggers reactivate.
        log.info("Owner company {} reactivate: card_capture_required (flag={}, hasCard={})",
                company.getId(), flagOn, hasCard);

        return ResponseEntity.ok(ReactivateBillingResponseDTO.builder()
                .action("card_capture_required")
                .redirectPath("/owner/billing/card")
                .status(company.getSubscriptionStatus()) // unchanged — no state mutation without payment
                .plan(company.getSubscriptionPlan())
                .message("Para reactivar tu cuenta, necesitás guardar un método de pago.")
                .reactivatedAt(null)
                .build());
    }

    // ==================== PRIVATE HELPERS ====================

    /**
     * Resolves the Company of the authenticated JWT user.
     *
     * Q-O3=C (2026-05-22): SUPERVISOR tiene los mismos accesos que OWNER. Buscamos OWNER
     * primero; si no tiene ese rol, buscamos SUPERVISOR. Multi-tenant safe: el caller solo
     * puede ver la empresa donde está enrollado.
     *
     * Pattern: SecurityUtils → userId → UserAccount → getCompaniesByRole(OWNER|SUPERVISOR).
     *
     * Throws EntityNotFoundException (404) if user has no company yet — this guards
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
            // Q-O3=C: si no tiene OWNER, intentar con SUPERVISOR
            companies = userCompanyContextService.getCompaniesByRole(user, UserRole.SUPERVISOR);
        }
        if (companies.isEmpty()) {
            throw new com.vinda.vinda.exception.EntityNotFoundException(
                    "No se encontró empresa para el usuario autenticado");
        }
        // An owner/supervisor has exactly one company per the V1.0 model.
        // We take the first element; if somehow multiple exist, billing shows the primary one.
        return companies.get(0);
    }
}
