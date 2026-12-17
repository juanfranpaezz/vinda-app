package com.vinda.vinda.controller.owner;

import com.vinda.vinda.model.dto.discount.DiscountValidateWizardRequestDTO;
import com.vinda.vinda.model.dto.discount.DiscountValidationResponseDTO;
import com.vinda.vinda.model.enums.SubscriptionPlan;
import com.vinda.vinda.service.DiscountCodeService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.util.Map;

/**
 * Endpoint para validar un código de descuento durante el wizard de onboarding.
 *
 * READ-ONLY preview — NO persiste DiscountUsage. La aplicación real del código
 * (applyCode) ocurre dentro de BusinessOnboardingServiceImpl.submitWizard(),
 * garantizando atomicidad con la creación de Company.
 *
 * Auth: isAuthenticated() — NO IS_OWNER — porque el usuario está completando el
 *   wizard y aún NO tiene Company (se crea al final del wizard). IS_OWNER devolvería
 *   403 ya que hasCompanyRole verifica roles existentes sobre companies creadas.
 *
 * Multi-tenant: los códigos de descuento son plataforma-wide (no tienen companyId).
 *   R-04 excluido explícitamente en el Javadoc de la entidad DiscountCode. El chequeo
 *   "esta empresa ya usó este código" se omite durante el wizard (company=null en
 *   DiscountCodeServiceImpl.doValidate) y se aplica en applyCode cuando la Company ya existe.
 *
 * Q4=CEO (PO 2026-05-17): solo los admins de VINDA gestionan códigos (CRUD).
 *   Los owners pueden validar para preview — necesario para mostrar precio con descuento.
 */
@Slf4j
@RestController
@RequestMapping("/api/owner/discount-codes")
@RequiredArgsConstructor
@PreAuthorize("isAuthenticated()")
public class OwnerDiscountController {

    // Canonical plan prices (ARS) — must stay in sync with BusinessOnboardingServiceImpl.PLAN_PRICES_ARS
    // and PLAN_CAPS in businessOnboardingAPI.js.
    // V1.5: replace with GET /api/public/plans/caps to eliminate this duplication.
    private static final Map<SubscriptionPlan, int[]> PLAN_PRICES_ARS = Map.of(
            SubscriptionPlan.ESENCIAL,   new int[]{9900,  8250},
            SubscriptionPlan.ASISTENTE,  new int[]{29900, 24900},
            SubscriptionPlan.SECRETARIA, new int[]{59900, 49900},
            SubscriptionPlan.OFICINA,    new int[]{99900, 83200}
    );
    // Index 0 = MONTHLY, index 1 = ANNUAL — must match BusinessOnboardingServiceImpl constants.
    private static final int PRICE_IDX_MONTHLY = 0;
    private static final int PRICE_IDX_ANNUAL  = 1;

    private final DiscountCodeService discountCodeService;

    /**
     * Preview un código de descuento para el wizard de onboarding (Step 3 — PlanResultStep).
     *
     * Valida el código contra el precio del plan+ciclo. NO escribe DiscountUsage.
     * El owner ve el precio con descuento antes de confirmar el wizard.
     *
     * Llama a DiscountCodeService.validate() (no applyCode) — sin side effects.
     * applyCode se invoca en BusinessOnboardingServiceImpl.submitWizard() con la Company recién creada.
     *
     * company=null porque el usuario aún no tiene Company durante el wizard.
     * doValidate() con company=null omite los checks de "ya usó este código" y plan-scoping.
     *
     * @param request code + planKey + billingCycle
     * @return DiscountValidationResponseDTO — applied=true con montos, o applied=false con razón
     */
    @PostMapping("/validate-wizard")
    public ResponseEntity<DiscountValidationResponseDTO> validateForWizard(
            @Valid @RequestBody DiscountValidateWizardRequestDTO request) {

        // Resolve plan
        SubscriptionPlan plan;
        try {
            plan = SubscriptionPlan.valueOf(request.getPlanKey().toUpperCase().strip());
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(
                DiscountValidationResponseDTO.builder()
                    .applied(false)
                    .reason("Plan no reconocido: '" + request.getPlanKey() + "'.")
                    .build());
        }

        // Resolve base price from planKey + billingCycle
        // "ANNUAL" → annual price index, anything else → monthly
        int[] prices = PLAN_PRICES_ARS.get(plan);
        if (prices == null) {
            // Defensive — all SubscriptionPlan enum values are in the map
            return ResponseEntity.badRequest().body(
                DiscountValidationResponseDTO.builder()
                    .applied(false)
                    .reason("No se encontraron precios para el plan: '" + request.getPlanKey() + "'.")
                    .build());
        }
        boolean isAnnual = "ANNUAL".equalsIgnoreCase(request.getBillingCycle().strip());
        BigDecimal baseAmount = new BigDecimal(isAnnual ? prices[PRICE_IDX_ANNUAL] : prices[PRICE_IDX_MONTHLY]);

        log.info("[OwnerDiscount] validate-wizard code='{}' plan={} cycle={} baseAmount={} (company=null: wizard pre-creation)",
                request.getCode(), plan, request.getBillingCycle(), baseAmount);

        // company=null — validate() with null company skips "already used" + plan-scoping checks.
        // Those checks are enforced at applyCode time when the Company exists.
        DiscountValidationResponseDTO result = discountCodeService.validate(
                request.getCode(), baseAmount, null);

        return ResponseEntity.ok(result);
    }
}
