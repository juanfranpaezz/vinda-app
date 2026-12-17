package com.vinda.vinda.scheduler;

import com.vinda.vinda.config.FeatureFlagConfig;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.enums.SubscriptionStatus;
import com.vinda.vinda.repository.CompanyRepository;
import com.vinda.vinda.service.AdminAuditLogService;
import com.vinda.vinda.service.mp.MpApiException;
import com.vinda.vinda.service.mp.MpPreapprovalClient;
import io.sentry.Sentry;
import io.sentry.SentryLevel;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * OR-10 (2026-04-24): Payment Reconciliation Scheduler.
 *
 * Problem: If an MP webhook is silently lost (network partition, MP outage, misconfigured
 * endpoint), VINDA has no way to detect that a payment succeeded (or failed) at MP.
 * A company can pay and stay SUSPENDED, or cancel and stay ACTIVE — both are P0 bugs.
 *
 * Solution: Every 15 minutes, compare each company's local subscriptionStatus against
 * the live MP preapproval status via GET /preapproval/{id}. On any mismatch, log a
 * HIGH-severity AdminAuditLog entry and capture a Sentry alert. V1 does NOT auto-correct
 * (human-in-the-loop); auto-healing is deferred to V1.1 once operational patterns are known.
 *
 * Activation: payment.reconciliation.enabled=true (default). Guard ensures the scheduler
 * is a no-op when billing feature flag is OFF — avoids false-drift alerts when billing dormant.
 *
 * Rate limiting: MP standard API limit is ~100 req/min. With batch=50 and a ~200ms inter-call
 * delay, max rate is ~5 req/sec = 300 req/min worst-case for batch flush. In practice batches
 * are tiny at V1 scale. TODO: add explicit rate-limit throttle when subscriber count > 200.
 *
 * Circuit breaker: if MP returns 5+ consecutive errors, the reconciler pauses for the rest
 * of the cycle and logs a CRITICAL alert. This prevents flooding MP with retries during an
 * MP outage or misconfigured credentials.
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "payment.reconciliation.enabled", havingValue = "true", matchIfMissing = true)
public class PaymentReconciliationScheduler {

    // Consecutive MP failure threshold before the circuit breaks for the run.
    // 5 chosen: enough to distinguish transient single-company errors from a systemic outage.
    static final int CIRCUIT_BREAKER_THRESHOLD = 5;

    // FIX-M1 (C-phase 2026-04-24): in-memory dedup guard for Sentry + audit log spam.
    // Without this, a company stuck in drift generates 96 Sentry events/day (every 15min × 4 × 24h).
    // Map is in-memory acceptable for V1 single-instance. Loss on restart = one extra alert after restart (acceptable).
    // Window: 1 hour. Entries older than 24h are pruned at end of each reconcile() run.
    private final ConcurrentHashMap<Long, Instant> lastDriftAlertedAt = new ConcurrentHashMap<>();

    // Dedup window: suppress repeat Sentry + audit log for the same company within this window.
    // 60 minutes chosen: balances ops visibility (alert once per hour max) vs. Sentry quota.
    static final int DRIFT_DEDUP_HOURS = 1;

    private final CompanyRepository companyRepository;
    private final MpPreapprovalClient mpPreapprovalClient;
    private final AdminAuditLogService adminAuditLogService;
    // Feature flag gate: skip reconciliation entirely when billing is dormant (flag OFF).
    // When flag OFF, no preapprovals are created and all mpPreapprovalIds are null, so the
    // reconciler would be a no-op anyway. Explicit guard makes the skip visible in logs.
    private final FeatureFlagConfig featureFlagConfig;

    // VINDA's own MP access token — same as used by MpPreapprovalServiceImpl.
    // Reconciliation uses VINDA's credentials, not per-company OAuth tokens (SaaS billing model).
    @Value("${mercadopago.vinda.access-token:}")
    private String vindaMpAccessToken;

    @Value("${payment.reconciliation.batch-size:50}")
    private int batchSize;

    /**
     * Runs every 15 minutes.
     *
     * cron expression "0 0/15 * * * *": at second 0 of every 15th minute.
     * Timezone: UTC (VPS default). Reconciliation is business-logic agnostic to timezone —
     * it detects drift at any hour, not just business hours (unlike TrialReminderScheduler).
     *
     * Transactional(readOnly=true): this method only reads from DB; audit log writes
     * happen inside AdminAuditLogServiceImpl which uses REQUIRES_NEW — they persist
     * independently even if the outer read-only transaction is rolled back.
     */
    @Scheduled(cron = "0 0/15 * * * *")
    @Transactional(readOnly = true)
    public void reconcile() {
        // Guard 1: skip when billing feature flag is OFF — no active preapprovals exist.
        if (!featureFlagConfig.isAutoChargeEnabled()) {
            log.debug("[PaymentReconciliation] Billing flag OFF — skipping reconciliation run.");
            return;
        }

        // Guard 2: skip when MP access token not configured — cannot call MP API.
        if (vindaMpAccessToken == null || vindaMpAccessToken.isBlank()) {
            log.warn("[PaymentReconciliation] vindaMpAccessToken not configured — skipping run. " +
                    "Set MERCADOPAGO_VINDA_ACCESS_TOKEN env var.");
            return;
        }

        log.info("[PaymentReconciliation] Starting reconciliation run (batchSize={}).", batchSize);

        // Load only companies with a non-null mpPreapprovalId — others have no MP subscription to check.
        // Pageable: cap to batchSize to respect MP rate limits. If more companies than batchSize,
        // the next cycle will re-check from the start (page 0). This is intentional: partial
        // coverage per cycle is acceptable since we run every 15 minutes. TODO V1.1: stateful
        // cursor-based batching when subscriber count exceeds 200.
        List<Company> candidates = companyRepository.findAllWithMpPreapprovalId(
                PageRequest.of(0, batchSize));

        if (candidates.isEmpty()) {
            log.info("[PaymentReconciliation] No companies with mpPreapprovalId found — nothing to reconcile.");
            return;
        }

        // FIX-M3 (C-phase 2026-04-24): warn ops when the batch is full — coverage may be incomplete.
        // If candidates.size() == batchSize, there may be more companies beyond page 0 that are NOT checked
        // this cycle. At V1 scale (<20 companies) this will not fire. TODO V1.1: stateful cursor pagination.
        if (candidates.size() == batchSize) {
            log.warn("[PaymentReconciliation] Batch full ({} companies). " +
                    "Coverage may be incomplete — companies beyond page 0 not checked this cycle. " +
                    "Consider raising PAYMENT_RECONCILIATION_BATCH_SIZE or moving to cursor pagination.",
                    batchSize);
        }

        log.info("[PaymentReconciliation] Checking {} companies.", candidates.size());

        // Metrics counters for the run summary log.
        int checked = 0;
        int driftsDetected = 0;
        // Circuit breaker: consecutive MP API failures counter.
        // Reset to 0 on any successful MP call; when it reaches the threshold, abort the run.
        AtomicInteger consecutiveMpErrors = new AtomicInteger(0);

        for (Company company : candidates) {
            // Circuit breaker: stop processing if MP is consistently failing this run.
            // This avoids hammering a down MP API with N×batch retries in rapid succession.
            if (consecutiveMpErrors.get() >= CIRCUIT_BREAKER_THRESHOLD) {
                String msg = String.format(
                        "[PaymentReconciliation] Circuit breaker OPEN after %d consecutive MP errors " +
                        "— aborting run at company %d. %d/%d companies processed, %d drifts so far.",
                        CIRCUIT_BREAKER_THRESHOLD, company.getId(), checked, candidates.size(), driftsDetected);
                log.error(msg);
                // Sentry CRITICAL: MP may be down — ops team must investigate.
                Sentry.withScope(scope -> {
                    scope.setLevel(SentryLevel.FATAL);
                    scope.setTag("scheduler", "PaymentReconciliation");
                    scope.setTag("event_type", "circuit_breaker_open");
                    Sentry.captureMessage(msg);
                });
                break;
            }

            try {
                boolean drift = processCompany(company, consecutiveMpErrors);
                checked++;
                if (drift) {
                    driftsDetected++;
                }
            } catch (Exception e) {
                // Per-company non-propagating: one failure must not kill the whole run.
                // The consecutiveMpErrors counter already tracks MP-specific failures inside
                // processCompany; catch here handles unexpected errors (NPE, DB anomaly).
                log.error("[PaymentReconciliation] Unexpected error for companyId={}: {}",
                        company.getId(), e.getMessage(), e);
                checked++;
            }
        }

        log.info("[PaymentReconciliation] Run complete — checked={}, drifts={}, total={}.",
                checked, driftsDetected, candidates.size());

        // Surface run-level Sentry warning when drifts detected (helps ops monitor trend over time).
        if (driftsDetected > 0) {
            String summary = String.format(
                    "[PaymentReconciliation] %d drift(s) detected in this run — check admin_audit_log for details.",
                    driftsDetected);
            Sentry.withScope(scope -> {
                scope.setLevel(SentryLevel.WARNING);
                scope.setTag("scheduler", "PaymentReconciliation");
                scope.setTag("event_type", "drift_summary");
                Sentry.captureMessage(summary);
            });
        }

        // FIX-M1 (C-phase 2026-04-24): prune dedup map entries older than 24h to prevent unbounded growth.
        // Without pruning, a high-churn environment (many companies cycling through drift states) would
        // accumulate entries indefinitely. 24h window is safe: alerts resume the next day at most.
        Instant now = Instant.now();
        lastDriftAlertedAt.entrySet().removeIf(e -> Duration.between(e.getValue(), now).toHours() > 24);
    }

    /**
     * Reconciles a single company's local subscription state against MP remote state.
     *
     * Package-private for unit testing — allows injecting a specific company without
     * needing a full Spring context or stubbed database (same pattern as TrialExpiryScheduler).
     *
     * @param company               the company to check (must have non-null mpPreapprovalId)
     * @param consecutiveMpErrors   shared circuit-breaker counter — incremented on MP failure,
     *                              reset to 0 on success
     * @return true if a drift was detected and logged, false if state is consistent or MP skipped
     */
    boolean processCompany(Company company, AtomicInteger consecutiveMpErrors) {
        String preapprovalId = company.getMpPreapprovalId();

        // Defensive: caller should have filtered these out, but guard explicitly.
        if (preapprovalId == null || preapprovalId.isBlank()) {
            log.warn("[PaymentReconciliation] companyId={} in candidate list but has null/blank mpPreapprovalId — skipping.",
                    company.getId());
            return false;
        }

        Optional<String> mpStatusOpt;
        try {
            mpStatusOpt = mpPreapprovalClient.fetchStatus(preapprovalId, vindaMpAccessToken);
            // Successful MP call — reset circuit breaker counter.
            consecutiveMpErrors.set(0);
        } catch (MpApiException e) {
            // MP infrastructure failure (5xx, timeout, network). Increment circuit breaker counter.
            // This company's state is left unchanged — no drift logged (we cannot determine truth).
            consecutiveMpErrors.incrementAndGet();
            // FIX-F1: mask preapprovalId in log (Ley 25.326 + PCI-adjacent; full ID in audit log DB only)
            log.warn("[PaymentReconciliation] MP API error for companyId={} preapprovalId={}: {} " +
                    "(consecutiveErrors={})",
                    company.getId(), maskPreapprovalId(preapprovalId), e.getMessage(), consecutiveMpErrors.get());
            return false;
        }

        if (mpStatusOpt.isEmpty()) {
            // MP returned 4xx (not found, token mismatch). Could mean the preapproval was
            // manually deleted from MP side, or the access token changed. Log at INFO — not a
            // drift per se, but warrants investigation.
            // Not counted as circuit-breaker error — 4xx is deterministic, not transient.
            // FIX-F1: mask preapprovalId in log (Ley 25.326 + PCI-adjacent; full ID in audit log DB only)
            log.warn("[PaymentReconciliation] companyId={} preapprovalId={} — MP returned not-found (4xx). " +
                    "Preapproval may have been manually removed from MP or token mismatch.",
                    company.getId(), maskPreapprovalId(preapprovalId));
            return false;
        }

        String mpStatus = mpStatusOpt.get().toLowerCase();
        SubscriptionStatus localStatus = company.getSubscriptionStatus();

        // Evaluate drift by comparing the two states.
        DriftScenario drift = classifyDrift(mpStatus, localStatus, company.getId());

        if (drift == DriftScenario.NONE) {
            log.debug("[PaymentReconciliation] companyId={} — no drift (mpStatus={}, localStatus={}).",
                    company.getId(), mpStatus, localStatus);
            return false;
        }

        // Drift detected — log to admin_audit_log + capture Sentry event.
        logDrift(company, preapprovalId, mpStatus, localStatus, drift);
        return true;
    }

    /**
     * Classifies the drift scenario based on MP status and local subscription status.
     *
     * Drift matrix (based on MP preapproval status docs and VINDA state machine):
     *
     * | MP status    | Local status        | Drift?    | Severity | Scenario                              |
     * |--------------|---------------------|-----------|----------|---------------------------------------|
     * | authorized   | ACTIVE              | NO        | -        | Normal state                          |
     * | authorized   | TRIAL               | NO        | -        | TRIAL companies don't use preapproval |
     * | authorized   | PENDING_PAYMENT     | NO        | -        | Webhook in-flight (normal window)     |
     * | authorized   | SUSPENDED/CANCELLED | YES (HIGH)| HIGH     | Payment succeeded, webhook lost       |
     * | authorized   | PAST_DUE            | YES (HIGH)| HIGH     | Payment recovered, webhook lost       |
     * | cancelled    | ACTIVE/PENDING      | YES (HIGH)| HIGH     | Cancellation webhook lost             |
     * | rejected     | ACTIVE/PENDING      | YES (HIGH)| HIGH     | Rejection webhook lost                |
     * | paused       | ACTIVE              | YES (MED) | MEDIUM   | Suspension webhook lost               |
     * | pending      | any                 | NO        | -        | MP processing, normal transient state |
     *
     * Note: authorized+PENDING_PAYMENT is explicitly NOT a drift because the reactivation
     * flow intentionally sets PENDING_PAYMENT and waits for the authorized webhook. The
     * PendingReactivationTimeoutScheduler handles the 24h timeout case separately.
     */
    private DriftScenario classifyDrift(String mpStatus, SubscriptionStatus localStatus, Long companyId) {
        return switch (mpStatus) {
            case "authorized" -> switch (localStatus) {
                // Payment confirmed by MP but company still suspended/cancelled — webhook was lost.
                // This is the primary P0 scenario: silent payment loss.
                case SUSPENDED, CANCELLED -> DriftScenario.MP_AUTHORIZED_LOCAL_NOT_ACTIVE;
                // Payment recovered but PAST_DUE not cleared — webhook lost after retry success.
                case PAST_DUE -> DriftScenario.MP_AUTHORIZED_LOCAL_NOT_ACTIVE;
                // Normal states — no drift.
                case ACTIVE, TRIAL, PENDING_PAYMENT -> DriftScenario.NONE;
            };
            case "cancelled", "rejected" -> switch (localStatus) {
                // MP cancelled/rejected but company still has billing-active status — webhook was lost.
                case ACTIVE, PENDING_PAYMENT -> DriftScenario.MP_CANCELLED_LOCAL_ACTIVE;
                // Normal: local already cancelled/suspended — no drift.
                case CANCELLED, SUSPENDED, TRIAL, PAST_DUE -> DriftScenario.NONE;
            };
            case "paused" -> switch (localStatus) {
                // MP paused (owner paused in MP UI) but local still ACTIVE — webhook lost.
                case ACTIVE -> DriftScenario.MP_PAUSED_LOCAL_ACTIVE;
                // All other states: either already non-active (acceptable) or PENDING (transient).
                default -> DriftScenario.NONE;
            };
            // "pending" and any unknown status: MP is in a transient or unknown state.
            // Do not flag as drift — wait for next cycle when MP has settled.
            default -> {
                log.debug("[PaymentReconciliation] companyId={} mpStatus='{}' — no drift rule, skipping.",
                        companyId, mpStatus);
                yield DriftScenario.NONE;
            }
        };
    }

    /**
     * Logs a drift event to admin_audit_log (severity=HIGH) and captures a Sentry alert.
     *
     * This is the V1 human-in-the-loop response: record everything, alert ops,
     * do NOT auto-correct. Auto-correction (flip subscriptionStatus to match MP) is
     * deferred to V1.1 once the false-positive rate and edge cases are understood
     * from real operational data.
     *
     * AdminAuditLogService.logWithDetails() uses REQUIRES_NEW — persists independently
     * of the caller's read-only transaction. This is critical: the audit log entry must
     * be committed even if the outer scheduler transaction rolls back.
     *
     * FIX-M1 (C-phase 2026-04-24): dedup guard — suppress repeat Sentry + audit log when drift
     * persists and nobody resolves it. Without dedup: 96 Sentry events/day per stuck company.
     * FIX-M2 (C-phase 2026-04-24): Sentry fallback — if audit log DB write fails, still fire
     * Sentry so ops sees the drift even when the DB is down.
     */
    private void logDrift(Company company, String preapprovalId,
                          String mpStatus, SubscriptionStatus localStatus,
                          DriftScenario scenario) {
        Long companyId = company.getId();

        // FIX-M1: dedup guard — check if we already alerted for this company within the dedup window.
        // This prevents Sentry quota exhaustion when a company is stuck in drift for hours.
        Instant now = Instant.now();
        Instant lastAlerted = lastDriftAlertedAt.get(companyId);
        if (lastAlerted != null && Duration.between(lastAlerted, now).toMinutes() < (DRIFT_DEDUP_HOURS * 60L)) {
            log.info("[PaymentReconciliation] Drift for companyId={} still active (scenario={}) — " +
                    "suppressing repeat alert (last alerted {} min ago, dedup window={}h).",
                    companyId, scenario.name(), Duration.between(lastAlerted, now).toMinutes(), DRIFT_DEDUP_HOURS);
            return; // skip Sentry + audit log on repeat within dedup window
        }
        // Record alert timestamp BEFORE writing audit log — so even if audit log throws,
        // the dedup entry is recorded and the fallback Sentry fires exactly once per window.
        lastDriftAlertedAt.put(companyId, now);

        String action = "PAYMENT_RECONCILIATION_DRIFT";
        String targetType = "COMPANY";

        Map<String, Object> details = new LinkedHashMap<>();
        // Full preapprovalId stored in DB audit log (internal, admin-only via /api/admin/audit-log).
        // Masked in application logs (stdout → Docker → potentially non-PCI log aggregators).
        details.put("preapprovalId", preapprovalId);
        details.put("mpStatus", mpStatus);
        details.put("localSubscriptionStatus", localStatus.name());
        details.put("driftScenario", scenario.name());
        details.put("severity", scenario.severity);
        details.put("companyName", company.getName());
        // Human-readable diagnosis for ops team reviewing the audit log.
        details.put("diagnosis", scenario.description);
        // V1 guardrail: explicitly document that no auto-correction was applied.
        details.put("autoCorrection", "NONE — human review required (V1 policy)");

        // null admin = system-generated event (same pattern as TrialExpiryScheduler logs).
        // "SYSTEM" IP indicates no user request was involved.
        // FIX-M2: wrap in try-catch — if DB is down, still fire Sentry so drift is not silently lost.
        try {
            adminAuditLogService.logWithDetails(null, action, targetType, companyId, details, "SYSTEM");
        } catch (Exception dbEx) {
            // Audit log DB write failed (DB down or table issue). Fire fallback Sentry so ops sees the drift.
            // REQUIRES_NEW in logWithDetails rolls back its own transaction; we catch here to ensure Sentry fires.
            log.error("[PaymentReconciliation] Failed to persist drift to audit log for companyId={} — " +
                    "firing fallback Sentry alert (DB likely degraded).", companyId, dbEx);
            Sentry.captureException(dbEx);
            // Continue to fire the drift Sentry alert below regardless of DB failure.
        }

        // FIX-F1 (C-phase 2026-04-24): mask preapprovalId in application log (stdout → Docker logs).
        // Full ID is already stored in admin_audit_log DB above (internal, admin-only).
        // Ley 25.326 + PCI-adjacent: payment-adjacent identifiers must not appear in plain application logs.
        log.warn("[PaymentReconciliation] DRIFT DETECTED companyId={} preapprovalId={} " +
                "mpStatus='{}' localStatus={} scenario={} severity={}",
                companyId, maskPreapprovalId(preapprovalId), mpStatus, localStatus, scenario.name(), scenario.severity);

        // Sentry alert: each drift is an individual event, tagged for easy filtering.
        // Level: ERROR for HIGH-severity drifts, WARNING for MEDIUM.
        // V1: Sentry.captureMessage is sufficient — no SentryEvent needed until structured alerts.
        SentryLevel sentryLevel = "HIGH".equals(scenario.severity) ? SentryLevel.ERROR : SentryLevel.WARNING;
        String sentryMessage = String.format(
                "[PaymentReconciliation] Drift companyId=%d: MP=%s local=%s — %s",
                companyId, mpStatus, localStatus, scenario.description);

        Sentry.withScope(scope -> {
            scope.setLevel(sentryLevel);
            scope.setTag("scheduler", "PaymentReconciliation");
            scope.setTag("event_type", "payment_drift");
            scope.setTag("drift_scenario", scenario.name());
            scope.setTag("severity", scenario.severity);
            scope.setTag("company_id", String.valueOf(companyId));
            Sentry.captureMessage(sentryMessage);
        });
    }

    /**
     * FIX-F1 (C-phase 2026-04-24): Masks a preapproval ID for safe inclusion in application logs.
     *
     * Rationale: mpPreapprovalId is a payment-adjacent identifier. Under Ley 25.326 (Argentine data
     * protection) and PCI-adjacent logging policy, such identifiers must not appear in plain
     * application logs (stdout → Docker → potentially non-PCI log aggregators).
     *
     * The full ID is retained in admin_audit_log DB (internal, admin-only) for forensics.
     *
     * Examples:
     *   "abc-1234567890-xyz" → "abc-***-xyz" (first 4 + "***" + last 4)
     *   "12345678"            → "***"          (length <= 8: fully masked)
     *   null/""               → "(null)"        (sentinel for debugging)
     *
     * Package-private for unit testing.
     */
    static String maskPreapprovalId(String id) {
        if (id == null || id.isBlank()) return "(null)";
        if (id.length() <= 8) return "***";
        return id.substring(0, 4) + "***" + id.substring(id.length() - 4);
    }

    /**
     * Drift scenario taxonomy for OR-10 reconciliation.
     *
     * Each scenario carries a human-readable description and severity for audit log + Sentry.
     * Severity levels: HIGH = P0 financial impact, MEDIUM = P1 product state inconsistency.
     *
     * OR-10 invariant: all scenarios are detect-only in V1. Auto-correction is V1.1.
     */
    enum DriftScenario {
        NONE(null, null),

        /**
         * MP shows the subscription as active/authorized, but local DB has company in
         * SUSPENDED or CANCELLED state. Root cause: the 'authorized' webhook was never
         * delivered (or was rejected/lost). P0: company paid but cannot access the product.
         */
        MP_AUTHORIZED_LOCAL_NOT_ACTIVE("HIGH",
                "MP preapproval is authorized but local status is not ACTIVE — " +
                "likely a silent webhook loss. Company paid but cannot access VINDA. IMMEDIATE ACTION REQUIRED."),

        /**
         * MP shows the subscription as cancelled or rejected, but local DB has company
         * in ACTIVE or PENDING_PAYMENT state. Root cause: cancellation/rejection webhook lost.
         * P0: company cancelled but still has access to paid features.
         */
        MP_CANCELLED_LOCAL_ACTIVE("HIGH",
                "MP preapproval is cancelled/rejected but local status is ACTIVE or PENDING_PAYMENT — " +
                "cancellation webhook likely lost. Company retains access it should not have. ACTION REQUIRED."),

        /**
         * MP shows the subscription as paused (owner paused their card in MP UI), but
         * local DB still shows ACTIVE. Root cause: 'paused' webhook lost.
         * MEDIUM: access control gap, revenue risk.
         */
        MP_PAUSED_LOCAL_ACTIVE("MEDIUM",
                "MP preapproval is paused but local status is ACTIVE — " +
                "pause webhook likely lost. Review subscription state.");

        final String severity;
        final String description;

        DriftScenario(String severity, String description) {
            this.severity = severity;
            this.description = description;
        }
    }
}
