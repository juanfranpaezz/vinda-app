package com.vinda.vinda.model.dto.onboarding;

import jakarta.validation.constraints.*;
import lombok.*;

import java.util.List;

/**
 * Payload recibido de POST /api/owner/business-onboarding/wizard.
 *
 * <p><b>Refactor 2026-05-06 (flujo único de registro, Q1=A):</b> los campos identitarios
 * del owner ({@code email}, {@code password}) fueron ELIMINADOS de este DTO. El endpoint
 * ahora requiere JWT ({@code @PreAuthorize("isAuthenticated()")}) — la identidad del
 * owner se obtiene del SecurityContext via {@code SecurityUtils.getCurrentUserAccount()}.
 * Razón: unificar el flujo de auth (única superficie pública = {@code /api/auth/register});
 * el wizard se invoca desde el panel del usuario logueado.
 *
 * <p>Campos estructurales de negocio:
 * <ul>
 *   <li>{@code businessName} — nombre del negocio (requerido). NO confundir con fullName del owner.</li>
 *   <li>{@code sucursales}, {@code salasPorSucursal}, {@code profesionales} — capacidad
 *       declarada para deducción tier server-side.</li>
 *   <li>{@code planeaCrecer} — suma 1 profesional al cálculo del tier (E-16).</li>
 *   <li>{@code deducedPlan} — plan calculado localmente por el frontend (cross-check).</li>
 *   <li>{@code selectedPlan} — plan elegido por el owner (puede diferir de deducedPlan).</li>
 *   <li>{@code billingCycle} — ciclo MONTHLY / ANNUAL.</li>
 *   <li>{@code enterpriseRecommended} — flag que indica que el backend sugirió Enterprise
 *       pero el owner eligió OFICINA igualmente (analytics).</li>
 *   <li>{@code selectedPlanPriceArs} — snapshot del precio al momento del confirm.
 *       E-12 anti-tampering: backend valida ±5% tolerance vs precio actual.</li>
 * </ul>
 *
 * <p>Casos de error post-refactor:
 * <ul>
 *   <li>HTTP 412 — email del usuario logueado no verificado (Q5=A).</li>
 *   <li>HTTP 409 — el usuario ya tiene OWNER role activo (Q6=A V1.0, BRK-004).</li>
 *   <li>HTTP 401 — sin JWT (manejado por Spring Security).</li>
 * </ul>
 */
@Data
@Builder(toBuilder = true)
@NoArgsConstructor
@AllArgsConstructor
public class WizardSubmitRequestDTO {

    // ── Identidad del negocio ────────────────────────────────────────────────
    // Refactor 2026-05-06: email/password eliminados — provienen del JWT.

    @NotBlank(message = "El nombre del negocio es obligatorio")
    @Size(min = 1, max = 255, message = "El nombre debe tener entre 1 y 255 caracteres")
    private String businessName;

    // ── Capacidad declarada (base del tier) ─────────────────────────────────

    @NotNull(message = "El número de sucursales es obligatorio")
    @Min(value = 1, message = "Debe tener al menos 1 sucursal")
    @Max(value = 999, message = "Número de sucursales fuera de rango")
    private Integer sucursales;

    /**
     * Salas por sucursal. Vacío = asumir 1 sala por sucursal (Q-D5-1=A sala virtual).
     *
     * SEC-WIZARD-VALIDATION (2026-05-06): @Max(999) previene Integer.MAX_VALUE bypass del tier.
     * Sin @Max, un attacker envía salasPorSucursal=[2147483647] → TierDeductionEngine deduce OFICINA
     * → selectedPlan=ESENCIAL queda bajo el deducido → no activa el plan-upgrade check (V-02 mitigado).
     * @Max(999) es mayor que cualquier cap de tier existente → corta el input antes del engine.
     */
    private List<@Min(value = 1, message = "Cada sala debe ser al menos 1")
                  @Max(value = 999, message = "Número de salas fuera de rango (máximo 999)")
                  Integer> salasPorSucursal;

    @NotNull(message = "El número de profesionales es obligatorio")
    @Min(value = 1, message = "Debe tener al menos 1 profesional")
    @Max(value = 9999, message = "Número de profesionales fuera de rango")
    private Integer profesionales;

    /** E-16: +1 profesional al cálculo del tier si el owner planea crecer este año. */
    private Boolean planeaCrecer;

    // ── Plan seleccionado ────────────────────────────────────────────────────

    /** Plan calculado por el frontend. Backend cross-valida; puede diferir de selectedPlan. */
    private String deducedPlan;

    @NotBlank(message = "El plan seleccionado es obligatorio")
    private String selectedPlan;

    @NotBlank(message = "El ciclo de facturación es obligatorio")
    private String billingCycle;

    /** Analytics: el owner eligió OFICINA aunque el threshold Enterprise fue sugerido. */
    private Boolean enterpriseRecommended;

    /**
     * E-12 anti-tampering: snapshot del precio (ARS) al momento del confirm.
     * Backend valida que el precio mostrado al usuario esté dentro del ±5% del precio actual.
     * NULL = no validar (sin precio en el payload).
     */
    private Integer selectedPlanPriceArs;

    /**
     * Optional discount code entered by the owner in Step 3 of the wizard.
     *
     * NULL = no discount. Non-null = backend calls DiscountCodeService.applyCode()
     * inside the same @Transactional as Company creation. If the code is invalid,
     * the entire wizard submit is rejected (Company NOT created). This prevents the
     * scenario where the owner expects a discount but the Company ends up at full price
     * due to a silent validation failure.
     *
     * Wizard discount codes apply to the subscription price at billing time
     * (not to the trial period itself — the trial is always free regardless).
     */
    private String discountCode;
}
