package com.vinda.vinda.service;

import com.vinda.vinda.model.dto.onboarding.TierPreviewRequestDTO;
import com.vinda.vinda.model.dto.onboarding.TierPreviewResponseDTO;
import com.vinda.vinda.model.dto.onboarding.WizardSubmitRequestDTO;
import com.vinda.vinda.model.dto.onboarding.WizardSubmitResponseDTO;
import com.vinda.vinda.model.entity.UserAccount;

/**
 * Servicio de onboarding de negocio via wizard de pricing.
 *
 * <p><b>Refactor 2026-05-06 (flujo único de registro, Q1=A):</b> el wizard ya NO crea
 * {@code UserAccount} — el usuario debe estar logueado (registro vía
 * {@code /api/auth/register} previamente). El service sólo crea {@code Company} +
 * {@code UserRoleAssignment(OWNER)} vinculado al UserAccount provisto.
 *
 * <p>Responsabilidades:
 * <ul>
 *   <li>Crear Company + UserRoleAssignment(OWNER) en una sola transacción atómica.</li>
 *   <li>Registrar plan, billingCycle y planSelectedAt desde la selección del wizard.</li>
 *   <li>Validar que el email del owner esté verificado (Q5=A → 412).</li>
 *   <li>Validar que el owner NO tenga ya OWNER role activo (Q6=A → 409, BRK-004).</li>
 *   <li>Proveer preview del tier deducido sin crear recursos (tier-preview, sigue público).</li>
 * </ul>
 *
 * <p>R-04 multi-tenant: este endpoint crea la empresa (no consulta datos de empresa
 * existente), por lo tanto el tenant filter no aplica aquí. La empresa se convierte
 * en el nuevo tenant al momento de su creación.
 */
public interface BusinessOnboardingService {

    /**
     * Registra un nuevo negocio para el usuario logueado.
     *
     * <p>Crea atómicamente:
     * <ol>
     *   <li>{@code Company} con subscriptionPlan, billingCycle, planSelectedAt, trialEndsAt.</li>
     *   <li>{@code UserRoleAssignment} con role=OWNER vinculando UserAccount → Company.</li>
     * </ol>
     *
     * @param request    payload del wizard (validado por controller)
     * @param currentUser UserAccount del JWT (NUNCA null, garantizado por @PreAuthorize)
     * @return datos de la empresa creada
     * @throws com.vinda.vinda.exception.EmailNotVerifiedException si el email del
     *         {@code currentUser} no está verificado (HTTP 412)
     * @throws com.vinda.vinda.exception.OwnerAlreadyExistsException si el {@code currentUser}
     *         ya tiene OWNER role activo (HTTP 409 — BRK-004 V1.0)
     * @throws com.vinda.vinda.exception.BadRequestException si plan upgrade bypass o
     *         price tampering (HTTP 400)
     */
    WizardSubmitResponseDTO submitWizard(WizardSubmitRequestDTO request, UserAccount currentUser);

    /**
     * Preview del tier deducido sin crear ningún recurso.
     *
     * <p>Endpoint público (sin auth) — el frontend lo usa como cross-check de su
     * algoritmo local (fallback silente si el backend está caído). Permanece bajo
     * {@code /api/public/business-onboarding/tier-preview} post-refactor 2026-05-06.
     *
     * @param request capacidad declarada del negocio
     * @return tier deducido + flag Enterprise
     */
    TierPreviewResponseDTO previewTier(TierPreviewRequestDTO request);
}
