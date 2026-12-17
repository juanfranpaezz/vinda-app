package com.vinda.vinda.service.impl;

import com.vinda.vinda.model.entity.Appointment;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.ProfessionalProfile;
import com.vinda.vinda.service.MpMarketplaceSplitService;
import com.vinda.vinda.service.PaypalProfessionalSplitService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.Optional;

/**
 * Implementación de {@link PaypalProfessionalSplitService}.
 *
 * <p>Modelo Laura (LF-7 2026-05-16, Q3=B):
 * <ul>
 *   <li>Reusa el toggle {@code Company.marketplaceSplitEnabled} via {@link MpMarketplaceSplitService#isSplitEnabled}
 *       — un solo switch controla split MP y PayPal. Owner decide qué profesionales tienen credenciales
 *       PayPal cargadas (granularidad fine).</li>
 *   <li>Bypass Q2=A: si profesional == owner → no hay split, owner cobra todo.</li>
 *   <li>Defensivo con credenciales vacías: si {@code paypalSplitActive=true} pero clientId/secret null →
 *       fallback al owner + log warning (igual que MP).</li>
 * </ul>
 *
 * <p>Las credenciales del profesional vienen del converter JPA ya desencriptadas — este service NO
 * desencripta ni encripta manualmente. NUNCA loguear el secret.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PaypalProfessionalSplitServiceImpl implements PaypalProfessionalSplitService {

    // Reusa la decisión de split-global y bypass Q2=A del service MP para evitar duplicar lógica.
    // Un solo toggle empresa-level + un solo bypass profesional=owner sirven para ambas pasarelas.
    private final MpMarketplaceSplitService mpMarketplaceSplitService;

    @Override
    public Optional<PaypalCredentials> resolveCredentialsForRemainingPayment(Appointment appointment, Company company) {
        if (!mpMarketplaceSplitService.isSplitEnabled(company)) {
            // Camino A: split apagado globalmente para la empresa — owner cobra todo.
            log.debug("PayPal split disabled for company {} — owner receives remaining USD payment",
                    company != null ? company.getId() : "null");
            return Optional.empty();
        }

        if (appointment == null || appointment.getProfessional() == null) {
            // Turno sin profesional asignado — owner cobra.
            log.debug("PayPal split: appointment {} has no professional — owner receives remaining USD payment",
                    appointment != null ? appointment.getId() : "null");
            return Optional.empty();
        }

        if (mpMarketplaceSplitService.isProfessionalSameAsOwner(appointment, company)) {
            // Q2=A bypass: profesional == owner — owner cobra todo (no tiene sentido dividir).
            log.info("[PayPal LF-7 Q2=A] Appointment {}: professional == owner — owner receives full USD remaining",
                    appointment.getId());
            return Optional.empty();
        }

        ProfessionalProfile professional = appointment.getProfessional();
        if (!Boolean.TRUE.equals(professional.getPaypalSplitActive())) {
            log.debug("Professional {} has paypalSplitActive=false — owner receives remaining USD payment",
                    professional.getId());
            return Optional.empty();
        }

        String clientId = professional.getPaypalClientId();
        String clientSecret = professional.getPaypalClientSecretEncrypted(); // JPA converter ya desencriptó
        if (clientId == null || clientId.isBlank() || clientSecret == null || clientSecret.isBlank()) {
            log.warn("Professional {} has paypalSplitActive=true but missing clientId/secret — fallback to owner. " +
                    "Owner should reload PayPal credentials for this professional.", professional.getId());
            return Optional.empty();
        }

        String mode = professional.getPaypalMode() != null ? professional.getPaypalMode() : "LIVE";
        log.info("[LF-7 Q3=B] PayPal split ACTIVE for appointment {}: professional {} receives the remaining USD payment (mode={})",
                appointment.getId(), professional.getId(), mode);
        return Optional.of(new PaypalCredentials(clientId, clientSecret, mode, professional.getId()));
    }

    @Override
    public Optional<ProfessionalProfile> resolvePayoutProfessional(Appointment appointment, Company company) {
        if (!mpMarketplaceSplitService.isSplitEnabled(company)) {
            return Optional.empty();
        }
        if (appointment == null || appointment.getProfessional() == null) {
            return Optional.empty();
        }
        if (mpMarketplaceSplitService.isProfessionalSameAsOwner(appointment, company)) {
            return Optional.empty();
        }
        ProfessionalProfile prof = appointment.getProfessional();
        if (!Boolean.TRUE.equals(prof.getPaypalSplitActive())) {
            return Optional.empty();
        }
        return Optional.of(prof);
    }
}
