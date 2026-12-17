package com.vinda.vinda.service;

import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.repository.CompanyRepository;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.Optional;

/**
 * Routes incoming WhatsApp messages to the correct VINDA company.
 *
 * Multi-tenant routing (WA-AI-04 fix, 2026-04-11):
 *   Looks up the receiving WABA phone number ID in the companies table.
 *   Each company stores its assigned Meta WABA phone number ID in Company.wabaPhoneNumberId.
 *   If no mapping is found, falls back to the configured demo company (hackathon fallback).
 *   In production (demo=false), no mapping → message is silently discarded.
 *
 * SEC: This prevents the critical tenant isolation failure where all inbound WA messages
 * from all companies' clients were routed to company 1 (hardcoded), allowing cross-tenant
 * data access and appointment creation in the wrong company context.
 *
 * @since 2026-04-10
 */
@Slf4j
@Service
public class WhatsAppRoutingService {

    /**
     * companyId fallback for when no WABA mapping is found.
     * Used ONLY in demo mode (WHATSAPP_DEMO_MODE=true).
     * Override via env var WHATSAPP_DEMO_COMPANY_ID if the demo seeder assigns a different ID.
     */
    @Value("${whatsapp.demo.company.id:1}")
    private Long demoCompanyId;

    /**
     * When true: unknown WABA phone number IDs fall back to demoCompanyId (hackathon mode).
     * When false: unknown WABA phone number IDs are rejected — null returned (production mode).
     * Default is false (fail-secure). Set WHATSAPP_DEMO_MODE=true explicitly for demo/hackathon environments.
     */
    @Value("${whatsapp.demo.mode:false}")
    private boolean demoMode;

    private final CompanyRepository companyRepository;

    /**
     * P0-4: Micrometer counter for inbound messages with no WABA mapping.
     *
     * Incremented when resolve() is called in production mode (demoMode=false) and the
     * wabaPhoneNumberId is not mapped to any active company. Each increment means a user
     * sent a WhatsApp message that was silently discarded — a silent revenue/support miss.
     *
     * Metric name "wab.unmapped.waba.id" with tag "service=whatsapp_routing".
     * Alert rule: wab_unmapped_waba_id_total > 0 in the last 5m → check tenant WABA config.
     *
     * Counter vs AtomicLong: Micrometer Counter is preferred because it integrates with
     * the existing Prometheus endpoint (actuator/prometheus already in application-prod.properties).
     */
    private final Counter unmappedWabaCounter;

    public WhatsAppRoutingService(CompanyRepository companyRepository, MeterRegistry meterRegistry) {
        this.companyRepository = companyRepository;
        // Counter registered once at construction — Micrometer deduplicates by name+tags
        this.unmappedWabaCounter = Counter.builder("wab.unmapped.waba.id")
                .description("Inbound WhatsApp messages with no WABA phone number ID mapping")
                .tag("service", "whatsapp_routing")
                .register(meterRegistry);
    }

    /**
     * Result bundle returned to the webhook controller.
     */
    public record RoutingResult(Long companyId, String sessionKey) {}

    /**
     * Resolves the target company for an incoming WhatsApp message.
     *
     * SEC WA-AI-04: Tenant isolation is enforced by looking up the receiving WABA
     * phone number ID in the database. Each tenant must have a unique wabaPhoneNumberId
     * registered in their Company record. Messages for unknown WABA numbers are rejected
     * in production mode (demoMode=false) or fall back to demo company in demo mode.
     *
     * @param senderPhone         the sender's phone number in E.164 format (e.g. "5491112345678")
     * @param receivingPhoneNumberId  the WABA phone number ID from webhook metadata.phone_number_id
     *                            (identifies which company's WA number received the message)
     * @return RoutingResult with the correct companyId and session key, or null if no mapping found
     *         (null signals the webhook controller to discard the message)
     */
    public RoutingResult resolve(String senderPhone, String receivingPhoneNumberId) {
        String sessionKey = "wa:" + senderPhone;

        // Primary: look up company by WABA phone number ID (multi-tenant routing)
        if (receivingPhoneNumberId != null && !receivingPhoneNumberId.isBlank()) {
            Optional<Company> company = companyRepository
                    .findByWabaPhoneNumberIdAndIsActiveTrue(receivingPhoneNumberId);

            if (company.isPresent()) {
                Long companyId = company.get().getId();
                log.debug("[WhatsApp] Routing phoneNumberId={} → companyId={}", receivingPhoneNumberId, companyId);
                return new RoutingResult(companyId, sessionKey);
            }

            // No mapping found
            if (!demoMode) {
                // P0-4: Increment alertable counter so monitoring can fire on unrecognised WABA IDs.
                // Each increment = one user message silently dropped — actionable ops signal.
                unmappedWabaCounter.increment();
                // [WAB][UNMAPPED-WABA] tag is grep-able in docker logs and can be used as an alert filter.
                log.error("[WAB][UNMAPPED-WABA] No active company mapped to phoneNumberId={} — " +
                                "discarding message (production mode). " +
                                "Check: SELECT id, name FROM companies WHERE waba_phone_number_id='{}' AND is_active=1",
                        receivingPhoneNumberId, receivingPhoneNumberId);
                return null;
            }

            // Demo mode: log warning but fall through to demo company
            log.warn("[WhatsApp] No company mapped to phoneNumberId={} — falling back to demo company {} (demo mode)",
                    receivingPhoneNumberId, demoCompanyId);
        }

        // Demo fallback: route to configured demo company
        log.debug("[WhatsApp] Demo routing → companyId={} sessionKey={}", demoCompanyId, sessionKey);
        return new RoutingResult(demoCompanyId, sessionKey);
    }
}
