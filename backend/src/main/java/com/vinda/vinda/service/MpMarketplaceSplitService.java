package com.vinda.vinda.service;

import com.vinda.vinda.model.entity.Appointment;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.ProfessionalProfile;

import java.util.Optional;

/**
 * Decides whether a Marketplace API split is enabled for a given company/appointment,
 * and resolves which professional's MP access token should be used for the payment.
 *
 * Modelo Laura (LF-7 2026-05-16, decisiones CEO Q1=A/Q2=A):
 * - SEÑA: SIEMPRE va al OWNER (token de la integration de la empresa).
 * - SALDO RESTANTE: si split activo + profesional asignado ≠ owner → token del profesional.
 *   Si profesional asignado == owner (Q2=A bypass) → token del owner.
 * - Camino A fallback: si flag off, empresa sin override activo, o profesional sin OAuth → todo al owner.
 *
 * Histórico (deprecated 2026-05-16):
 * - LF-6 2026-04-28: invertido — la seña iba al profesional, el resto al owner. Modelo Laura
 *   invierte exactamente eso: seña al owner, resto al profesional.
 *
 * Implementado en MpMarketplaceSplitServiceImpl.
 */
public interface MpMarketplaceSplitService {

    /**
     * Returns true if the Marketplace split flow is active for this company.
     *
     * Evaluation order:
     * 1. Company.marketplaceSplitEnabled override (explicit per-business).
     *    - TRUE  → active regardless of global flag.
     *    - FALSE → inactive regardless of global flag.
     *    - NULL  → fall through to global flag.
     * 2. Global flag vinda.marketplace.split.enabled (application.properties).
     *    - TRUE  → active for all companies without a per-business override.
     *    - FALSE → inactive (Camino A fallback for all).
     *
     * @param company the company to check
     * @return true if split is enabled for this company
     */
    boolean isSplitEnabled(Company company);

    /**
     * LF-7 (2026-05-16, Q1=A invertido + Q2=A bypass): resolves the MP access token to use
     * for the REMAINING PAYMENT (saldo restante) of an appointment.
     *
     * <p>Reglas modelo Laura:
     * <ul>
     *   <li>Split NO activo → empty (Camino A: owner cobra el resto).</li>
     *   <li>Split activo + profesional asignado == owner (Q2=A bypass) → empty (owner cobra todo).</li>
     *   <li>Split activo + profesional asignado != owner + tiene OAuth válido → token del profesional.</li>
     *   <li>Split activo + profesional sin OAuth válido → empty (Camino A fallback: owner cobra).</li>
     * </ul>
     *
     * <p>IMPORTANTE: este método NO debe usarse para la SEÑA. La seña siempre va al owner
     * (modelo Laura Q1=A invertido). Solo se usa para el saldo restante.
     *
     * @param appointment the appointment being charged
     * @param company     the company (used to check split enabled)
     * @return Optional with the professional's MP access token (resto al profesional), or empty for owner-receives-all
     */
    Optional<String> resolveAccessTokenForRemainingPayment(Appointment appointment, Company company);

    /**
     * @deprecated Desde LF-7 (2026-05-16 Q1=A invertido), la seña siempre va al owner.
     *             Este método queda como compat shim que SIEMPRE retorna empty para que
     *             callers existentes caigan al token del owner por defecto.
     *             Para el saldo restante usar {@link #resolveAccessTokenForRemainingPayment(Appointment, Company)}.
     */
    @Deprecated
    default Optional<String> resolveAccessToken(Appointment appointment, Company company) {
        // LF-7: la seña ya no va al profesional bajo el modelo Laura — siempre owner.
        return Optional.empty();
    }

    /**
     * Returns the ProfessionalProfile that should receive the split payment for this appointment,
     * or empty if Camino A fallback applies (owner cobra todo).
     *
     * <p>LF-7 (2026-05-16): incluye el bypass Q2=A — si el profesional asignado al turno
     * coincide con el owner (la dueña atiende sus propios turnos, caso típico Laura),
     * NO hay split aunque el flag esté activo (devuelve empty).
     *
     * <p>Used by dashboard reconciliation (/professional/me/payouts) to attribute payments.
     *
     * @param appointment the appointment
     * @param company     the company
     * @return Optional with the target professional, or empty if no split target
     */
    Optional<ProfessionalProfile> resolvePayoutProfessional(Appointment appointment, Company company);

    /**
     * LF-7 (2026-05-16, Q2=A): retorna true si el profesional asignado al turno es el mismo
     * UserAccount que el owner de la empresa. En ese caso el split se bypassea (es la misma
     * persona — no tiene sentido tener 2 cobros separados llegando a la misma cuenta MP).
     *
     * <p>Compara {@code appointment.professional.userAccount.id} con {@code company.owner.id}.
     * Retorna false si cualquiera de los dos es null (defensive).
     *
     * @param appointment turno con profesional asignado
     * @param company     empresa con owner
     * @return true si profesional == owner (mismo UserAccount)
     */
    boolean isProfessionalSameAsOwner(Appointment appointment, Company company);

    /**
     * LF-7 (2026-05-16, Q5=A): retorna true si el {@code collector_id} de un payment MP
     * coincide con el {@code mpUserId} de ALGÚN profesional con split activo en la empresa.
     *
     * <p>Usado por el cross-tenant guard del webhook MP del SALDO RESTANTE para aceptar
     * pagos que llegaron a la cuenta MP del profesional (no del owner) cuando el split está activo.
     *
     * <p>Sin este check, el guard rechazaría todos los webhooks del resto cuando el split
     * está invertido (modelo Laura): el resto va al profesional → collector_id = profesional →
     * mismatch contra owner → reject → turnos en limbo.
     *
     * @param collectorId el collector_id (mpUserId) que viene en el webhook MP
     * @param company     la empresa donde está el appointment
     * @return true si el collectorId coincide con algún profesional con split activo
     */
    boolean isCollectorIdAnyActiveProfessional(String collectorId, Company company);
}
