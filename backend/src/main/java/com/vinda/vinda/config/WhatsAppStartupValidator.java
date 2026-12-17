package com.vinda.vinda.config;

import com.vinda.vinda.repository.CompanyRepository;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/**
 * Startup validator for WhatsApp Business Account configuration.
 *
 * Runs after the bean context is fully wired (PostConstruct) so that
 * CompanyRepository is available for DB queries.
 *
 * P0-1: Logs the resolved value of WHATSAPP_DEMO_MODE at boot. If the prod
 *       profile is active AND demoMode==true, throws IllegalStateException
 *       so the container fails fast — prevents silent cross-tenant routing
 *       of all inbound WA messages to a single demo company (audit finding G.1).
 *
 * P0-3: Counts active companies with and without wabaPhoneNumberId.
 *       A company without wabaPhoneNumberId is a "silent dead zone" — inbound
 *       WA messages to its number will be discarded with no routing (audit finding G.4).
 *       Both counts are logged at WARN level when unmapped companies exist, INFO otherwise.
 *
 * Profile: excluded from "test" profile to avoid needing a real DB in unit tests.
 *
 * @since 2026-04-23 (WAB Webhook Audit W22 — P0 hardening)
 */
@Slf4j
@Component
@Profile("!test")
@RequiredArgsConstructor
public class WhatsAppStartupValidator {

    /**
     * Mirrors the same property read by WhatsAppRoutingService.
     * Declared here so the validator sees the exact resolved value at boot time.
     * Default false (fail-secure): unknown WABA IDs rejected in production.
     */
    @Value("${whatsapp.demo.mode:false}")
    private boolean demoMode;

    /**
     * Active Spring profile — used to determine whether demoMode=true is fatal.
     */
    @Value("${spring.profiles.active:default}")
    private String activeProfile;

    private final CompanyRepository companyRepository;

    /**
     * P0-1: Assert WHATSAPP_DEMO_MODE is false in production.
     * P0-3: Log mapped vs unmapped company counts.
     *
     * Called once at startup, before the application begins serving requests.
     * Any thrown exception here aborts startup (Spring @PostConstruct contract).
     */
    @PostConstruct
    public void validateWhatsAppConfiguration() {
        logDemoModeStatus();
        logWabaMappingCounts();
    }

    // -------------------------------------------------------------------------
    // P0-1: WHATSAPP_DEMO_MODE assertion
    // -------------------------------------------------------------------------

    /**
     * Logs the resolved value of WHATSAPP_DEMO_MODE.
     *
     * In the prod profile, demoMode=true means all unrecognised inbound WA messages
     * are silently routed to the hardcoded demo company — a critical multi-tenant
     * isolation breach (audit W22 finding E). Fail-loud at startup rather than
     * fail-silently at runtime.
     *
     * R-04: multi-tenant correctness is non-negotiable.
     */
    private void logDemoModeStatus() {
        if (demoMode) {
            // demoMode=true is intentional in dev/demo environments; fatal only in prod
            if ("prod".equals(activeProfile)) {
                // [WAB][DEMO-MODE-PROD] tag makes this grep-able in docker logs and alerts
                log.error("[WAB][DEMO-MODE-PROD] CRITICAL: WHATSAPP_DEMO_MODE=true in PRODUCTION profile. " +
                        "All unrecognised inbound WhatsApp messages will be routed to the demo company — " +
                        "cross-tenant data exposure. Set WHATSAPP_DEMO_MODE=false and restart.");
                throw new IllegalStateException(
                        "[WAB][DEMO-MODE-PROD] WHATSAPP_DEMO_MODE must be false in production. " +
                        "Set env var WHATSAPP_DEMO_MODE=false.");
            } else {
                log.warn("[WAB][STARTUP] WHATSAPP_DEMO_MODE=true (profile={}). " +
                        "Demo/dev mode: unknown WABA IDs fall back to demo company. " +
                        "Do NOT deploy with this setting in production.", activeProfile);
            }
        } else {
            log.info("[WAB][STARTUP] WHATSAPP_DEMO_MODE=false (profile={}). " +
                    "Production mode: unknown WABA IDs are rejected — correct multi-tenant posture.", activeProfile);
        }
    }

    // -------------------------------------------------------------------------
    // P0-3: WABA mapping coverage
    // -------------------------------------------------------------------------

    /**
     * Counts active companies with and without wabaPhoneNumberId.
     *
     * A company without a WABA phone number ID is a "silent dead zone":
     * any WhatsApp message sent to its number will be discarded (demoMode=false)
     * or incorrectly routed to the demo company (demoMode=true). Both outcomes
     * are invisible to the business owner without this log.
     *
     * Logs at WARN when unmapped companies exist so monitoring alerts can fire.
     * Tag [WAB][WABA-UNMAPPED-COMPANIES] is grep-able in docker logs.
     */
    private void logWabaMappingCounts() {
        try {
            // countByIsActiveTrue() is a fast COUNT(*) — no full table scan
            long totalActive = companyRepository.countByIsActiveTrue();

            // Count companies with a non-null wabaPhoneNumberId
            // Uses the dedicated query that avoids loading all entities
            long mapped = companyRepository.countActiveWithWabaPhoneNumberId();
            long unmapped = totalActive - mapped;

            if (unmapped > 0) {
                // WARN — actionable: these businesses cannot receive WA replies
                log.warn("[WAB][WABA-UNMAPPED-COMPANIES] {} of {} active companies have NO wabaPhoneNumberId mapped. " +
                        "Inbound WhatsApp messages for those businesses will be discarded (demoMode=false) " +
                        "or misrouted (demoMode=true). " +
                        "Run: SELECT id, name FROM companies WHERE is_active=1 AND waba_phone_number_id IS NULL",
                        unmapped, totalActive);
            } else {
                log.info("[WAB][STARTUP] All {} active companies have wabaPhoneNumberId mapped. " +
                        "WhatsApp routing coverage: 100%.", totalActive);
            }

            // Always log both counts for audit trail regardless of warning state
            log.info("[WAB][STARTUP] WABA mapping summary — total_active={} mapped={} unmapped={}",
                    totalActive, mapped, unmapped);

        } catch (Exception e) {
            // DB unavailable at startup is a separate concern — don't mask it, log clearly
            log.error("[WAB][STARTUP] Unable to query WABA mapping counts at startup: {}. " +
                    "Continuing — this check is non-fatal.", e.getMessage());
        }
    }
}
