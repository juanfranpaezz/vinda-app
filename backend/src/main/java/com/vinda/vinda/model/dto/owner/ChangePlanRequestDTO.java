package com.vinda.vinda.model.dto.owner;

import com.vinda.vinda.model.enums.SubscriptionPlan;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Request body for POST /api/owner/billing/change-plan.
 *
 * MVP behaviour (Fase E, V1): endpoint returns 501 NOT_IMPLEMENTED — plan changes
 * are handled manually. Full automated proration scheduled for V1.1 (D2 2026-04-19).
 * DTO is defined now so the frontend can wire up the call without a second contract change.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class ChangePlanRequestDTO {

    /**
     * The plan the owner wants to switch to.
     * Must be one of ESENCIAL / ASISTENTE / SECRETARIA / OFICINA (Pricing V3, D1 2026-04-19).
     */
    @NotNull(message = "El plan de destino es obligatorio")
    private SubscriptionPlan targetPlan;
}
