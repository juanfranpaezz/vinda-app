package com.vinda.vinda.model.dto.discount;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Request body for POST /api/owner/discount-codes/validate-wizard.
 *
 * Used by the business onboarding wizard (Step 3 — PlanResultStep) to preview
 * the discounted price before the owner confirms and creates the Company.
 *
 * billingCycle is required so the backend can look up the correct base price
 * (monthly vs annual). planKey maps to SubscriptionPlan enum names.
 *
 * This endpoint is owner-facing (validate only, no write) — it calls
 * DiscountCodeService.validate() which does NOT persist a DiscountUsage row.
 * The actual applyCode() is called later inside BusinessOnboardingServiceImpl.submitWizard()
 * when the wizard completes, ensuring atomicity with Company creation.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class DiscountValidateWizardRequestDTO {

    @NotBlank(message = "El código de descuento es obligatorio")
    @Size(min = 3, max = 50, message = "El código debe tener entre 3 y 50 caracteres")
    private String code;

    @NotBlank(message = "El plan es obligatorio")
    private String planKey;

    @NotBlank(message = "El ciclo de facturación es obligatorio")
    private String billingCycle;
}
