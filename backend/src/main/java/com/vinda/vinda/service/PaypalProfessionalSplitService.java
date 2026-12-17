package com.vinda.vinda.service;

import com.vinda.vinda.model.entity.Appointment;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.ProfessionalProfile;

import java.util.Optional;

/**
 * Decide si el split PayPal por profesional está activo para una empresa/turno
 * y resuelve qué credenciales PayPal (clientId + clientSecret) usar para el cobro.
 *
 * <p>Modelo Laura (LF-7 2026-05-16, Q3=B):
 * <ul>
 *   <li>Seña USD: SIEMPRE va al PayPal del OWNER (paralelo a MP — modelo Laura invertido).</li>
 *   <li>Saldo restante USD: si split activo + profesional ≠ owner + profesional tiene credenciales válidas
 *       → credenciales PayPal del profesional. Sino → credenciales PayPal del owner.</li>
 * </ul>
 *
 * <p>Reusa el mismo toggle {@code Company.marketplaceSplitEnabled} que MP — un solo switch global por empresa
 * controla ambos splits (MP + PayPal). Si el owner quiere split MP pero no PayPal, simplemente NO carga
 * credenciales PayPal al profesional (paypalSplitActive=false).
 *
 * <p>Diferencia clave vs MP: no hay OAuth. El owner pega manualmente clientId + clientSecret del profesional
 * (PayPal NO ofrece OAuth Connect simple para uso general; las apps con Connect requieren certificación).
 *
 * <p>Implementado en {@link com.vinda.vinda.service.impl.PaypalProfessionalSplitServiceImpl}.
 */
public interface PaypalProfessionalSplitService {

    /**
     * Resuelve las credenciales PayPal a usar para el SALDO RESTANTE en USD de un turno.
     *
     * <p>Reglas:
     * <ul>
     *   <li>Split global (Company.marketplaceSplitEnabled) NO activo → empty (owner cobra).</li>
     *   <li>Profesional asignado == owner (Q2=A bypass) → empty (owner cobra todo).</li>
     *   <li>Profesional con paypalSplitActive=false → empty (owner cobra).</li>
     *   <li>Profesional con credenciales PayPal vacías → empty + log warning.</li>
     *   <li>Caso feliz: credenciales del profesional para que el resto USD vaya a SU cuenta PayPal.</li>
     * </ul>
     *
     * <p>NO se debe usar para la seña — la seña USD siempre va al owner.
     *
     * @param appointment turno con profesional asignado
     * @param company     empresa del turno
     * @return Optional con las credenciales del profesional ({@link PaypalCredentials}) o empty si owner cobra
     */
    Optional<PaypalCredentials> resolveCredentialsForRemainingPayment(Appointment appointment, Company company);

    /**
     * Retorna el {@link ProfessionalProfile} que recibe el split PayPal del turno, o empty si owner cobra.
     *
     * <p>Espejo de {@link MpMarketplaceSplitService#resolvePayoutProfessional}. Aplica el mismo bypass
     * Q2=A (profesional == owner → empty).
     */
    Optional<ProfessionalProfile> resolvePayoutProfessional(Appointment appointment, Company company);

    /**
     * Holder inmutable de credenciales PayPal (clientId + clientSecret en CLARO + mode).
     * Se construye internamente desde {@link ProfessionalProfile} o {@link Company} con el secret
     * ya DESENCRIPTADO por el converter JPA. No es persistible. NO loguear.
     */
    final class PaypalCredentials {
        private final String clientId;
        private final String clientSecret;
        private final String mode;
        private final Long professionalId; // null si las credenciales vienen del owner

        public PaypalCredentials(String clientId, String clientSecret, String mode, Long professionalId) {
            this.clientId = clientId;
            this.clientSecret = clientSecret;
            this.mode = mode;
            this.professionalId = professionalId;
        }

        public String getClientId() {
            return clientId;
        }

        public String getClientSecret() {
            return clientSecret;
        }

        public String getMode() {
            return mode;
        }

        public Long getProfessionalId() {
            return professionalId;
        }
    }
}
