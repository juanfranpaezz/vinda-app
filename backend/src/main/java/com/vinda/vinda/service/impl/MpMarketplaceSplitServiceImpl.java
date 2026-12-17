package com.vinda.vinda.service.impl;

import com.vinda.vinda.model.entity.Appointment;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.ProfessionalProfile;
import com.vinda.vinda.repository.ProfessionalProfileRepository;
import com.vinda.vinda.service.MpMarketplaceSplitService;
import com.vinda.vinda.utils.TimezoneUtils;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

/**
 * Implementación de MpMarketplaceSplitService.
 *
 * Decide si el split de marketplace está activo para un turno dado y
 * cuál es el access token de MP que se debe usar para el cobro.
 *
 * Camino B (LF-6 2026-04-28, decisión CEO Q-LF-6=B):
 * - Modelo 1:1: 1 pago → 1 destino (profesional con OAuth activo).
 * - Camino A fallback: si flag off, empresa sin override, o profesional sin OAuth.
 *
 * Anti-patrón: NO hardcodear 4 alias de Laura (feedback_no_hardcode_configurable.md).
 * Cada empresa y cada profesional configuran sus propios destinos via UI.
 *
 * R-04 multi-tenant: isSplitEnabled toma Company para no mezclar tenants.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class MpMarketplaceSplitServiceImpl implements MpMarketplaceSplitService {

    // LF-7 (2026-05-16, Q5=A): inyectado para validar collector_id contra mpUserId de profesionales
    // con split activo en la empresa. Hace una sola query por company al evaluar el guard.
    private final ProfessionalProfileRepository professionalProfileRepository;

    /**
     * Global feature flag from application.properties.
     * Default: false — Camino A (owner receives all payments) unless explicitly enabled.
     *
     * Override per empresa: Company.marketplaceSplitEnabled (nullable).
     *   - TRUE  → active regardless of global flag.
     *   - FALSE → inactive regardless of global flag.
     *   - NULL  → uses global flag value.
     */
    @Value("${vinda.marketplace.split.enabled:false}")
    private boolean globalSplitEnabled;

    @Override
    public boolean isSplitEnabled(Company company) {
        if (company == null) {
            return false;
        }
        // Per-company override takes priority over global flag.
        // NULL = no override configured → fall through to global flag.
        Boolean companyOverride = company.getMarketplaceSplitEnabled();
        if (companyOverride != null) {
            if (log.isDebugEnabled()) {
                log.debug("Marketplace split for company {}: per-company override={}", company.getId(), companyOverride);
            }
            return companyOverride;
        }
        // No override: use global flag from application.properties
        if (log.isDebugEnabled()) {
            log.debug("Marketplace split for company {}: using global flag={}", company.getId(), globalSplitEnabled);
        }
        return globalSplitEnabled;
    }

    /**
     * LF-7 (2026-05-16, Q1=A invertido + Q2=A bypass): resuelve el access token para el
     * SALDO RESTANTE bajo modelo Laura.
     *
     * <p>Modelo Laura (invertido respecto a LF-6):
     * <ul>
     *   <li>Seña → SIEMPRE token del owner (este método NO se llama para la seña).</li>
     *   <li>Resto → token del profesional asignado SI split activo Y profesional ≠ owner.</li>
     *   <li>Q2=A bypass: si profesional == owner (la dueña atiende), el resto también va al owner.</li>
     * </ul>
     */
    @Override
    public Optional<String> resolveAccessTokenForRemainingPayment(Appointment appointment, Company company) {
        if (!isSplitEnabled(company)) {
            // Camino A fallback: flag off or company override disabled — owner receives all.
            log.debug("Split disabled for company {} — owner receives the remaining payment",
                    company != null ? company.getId() : "null");
            return Optional.empty();
        }

        ProfessionalProfile professional = appointment.getProfessional();
        if (professional == null) {
            // Turno sin profesional (e.g. alquiler de espacio) — Camino A fallback.
            log.debug("Appointment {} has no professional — owner receives the remaining payment",
                    appointment.getId());
            return Optional.empty();
        }

        // Q2=A bypass: si la profesional asignada es la owner de la empresa, NO hay split — la misma
        // persona cobra todo. Evita el caso "Laura atiende su propio turno" donde la seña va a la cuenta
        // MP-owner de Laura y el resto iría a la cuenta MP-profesional de Laura. Confuso para conciliación.
        if (isProfessionalSameAsOwner(appointment, company)) {
            log.info("[LF-7 Q2=A bypass] Appointment {}: professional == owner ({}). " +
                    "Skipping split for remaining payment — owner receives full amount.",
                    appointment.getId(),
                    company != null && company.getOwner() != null ? company.getOwner().getId() : "null");
            return Optional.empty();
        }

        // Must have marketplaceSplitActive flag set by owner explicitly.
        if (!Boolean.TRUE.equals(professional.getMarketplaceSplitActive())) {
            log.debug("Professional {} (appointment {}) has marketplaceSplitActive=false — owner receives the remaining payment",
                    professional.getId(), appointment.getId());
            return Optional.empty();
        }

        String accessToken = professional.getMpAccessToken();
        if (accessToken == null || accessToken.isBlank()) {
            // Professional authorized in VINDA but token not yet obtained (shouldn't happen normally).
            log.warn("Professional {} has marketplaceSplitActive=true but mpAccessToken is null/blank — owner receives the remaining payment. " +
                    "Owner should reconnect professional's OAuth via /api/professionals/{id}/mp-oauth/connect.",
                    professional.getId());
            return Optional.empty();
        }

        // Check token expiry — if expired, fall back to owner rather than charging with invalid token.
        // ProfessionalOAuthTokenRefreshScheduler should prevent expiry, but defensive check here.
        LocalDateTime expiresAt = professional.getMpTokenExpiresAt();
        if (isTokenExpired(expiresAt)) {
            log.warn("Professional {} MP OAuth token expired (expiresAt={}) — owner receives the remaining payment. " +
                    "ProfessionalOAuthTokenRefreshScheduler should have renewed it.",
                    professional.getId(), expiresAt);
            return Optional.empty();
        }

        log.info("[LF-7] Remaining payment split ACTIVE for appointment {}: professional {} (mpUserId={}) receives the remaining payment",
                appointment.getId(), professional.getId(), professional.getMpUserId());
        return Optional.of(accessToken);
    }

    @Override
    public Optional<ProfessionalProfile> resolvePayoutProfessional(Appointment appointment, Company company) {
        if (!isSplitEnabled(company)) {
            return Optional.empty();
        }
        ProfessionalProfile professional = appointment.getProfessional();
        if (professional == null) {
            return Optional.empty();
        }
        // Q2=A bypass: profesional == owner ⇒ no hay payout separado al profesional, va todo al owner.
        if (isProfessionalSameAsOwner(appointment, company)) {
            return Optional.empty();
        }
        if (!Boolean.TRUE.equals(professional.getMarketplaceSplitActive())) {
            return Optional.empty();
        }
        return Optional.of(professional);
    }

    /**
     * LF-7 (2026-05-16, Q2=A): compara el UserAccount del profesional asignado con el owner
     * de la empresa. Defensive: si cualquiera es null → false (no aplica bypass por defecto).
     *
     * <p>Hibernate puede entregar proxies LAZY tanto para professional.userAccount como para
     * company.owner — comparamos por ID para evitar problemas de identidad de proxies.
     */
    @Override
    public boolean isProfessionalSameAsOwner(Appointment appointment, Company company) {
        if (appointment == null || company == null) {
            return false;
        }
        ProfessionalProfile professional = appointment.getProfessional();
        if (professional == null || professional.getUserAccount() == null) {
            return false;
        }
        if (company.getOwner() == null) {
            return false;
        }
        Long professionalUserId = professional.getUserAccount().getId();
        Long ownerUserId = company.getOwner().getId();
        if (professionalUserId == null || ownerUserId == null) {
            return false;
        }
        return professionalUserId.equals(ownerUserId);
    }

    /**
     * LF-7 (2026-05-16, Q5=A): valida si el collector_id de un webhook MP corresponde a
     * algún profesional con split activo en la empresa. Usado por el cross-tenant guard
     * del saldo restante (no del deposit).
     *
     * <p>Query: lookup directo por company + marketplaceSplitActive=true en el repository.
     * Evita escanear todos los profesionales del sistema. Si no hay match → false (guard rechaza).
     */
    @Override
    public boolean isCollectorIdAnyActiveProfessional(String collectorId, Company company) {
        if (collectorId == null || collectorId.isBlank() || company == null) {
            return false;
        }
        // Cargamos los profesionales de la company. Filtramos por marketplaceSplitActive en memoria
        // porque el repositorio no tiene un finder específico por company + active. La cardinalidad
        // típica son <30 profesionales por empresa — el costo es despreciable comparado con el roundtrip
        // adicional que requeriría un finder dedicado.
        List<ProfessionalProfile> companyProfessionals = professionalProfileRepository.findByCompany(company);
        for (ProfessionalProfile prof : companyProfessionals) {
            if (Boolean.TRUE.equals(prof.getMarketplaceSplitActive())
                    && prof.getMpUserId() != null
                    && collectorId.equals(prof.getMpUserId())) {
                log.debug("[LF-7 Q5=A] collector_id {} matches professional {} (company {}) — webhook accepted",
                        collectorId, prof.getId(), company.getId());
                return true;
            }
        }
        return false;
    }

    /**
     * Returns true if the access token is expired or will expire within 5 minutes.
     * Mirrors the logic in PaymentIntegration.isTokenExpired() for consistency.
     *
     * NULL expiresAt = token never expires (some MP app configurations).
     */
    private boolean isTokenExpired(LocalDateTime expiresAt) {
        if (expiresAt == null) return false;
        // 5-minute buffer: mirrors PaymentIntegration.isTokenExpired() — prevents last-second race
        return TimezoneUtils.nowDateTimeFallback().isAfter(expiresAt.minusMinutes(5));
    }
}
