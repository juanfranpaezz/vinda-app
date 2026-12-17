package com.vinda.vinda.model.dto.plan;

import com.vinda.vinda.model.enums.SubscriptionPlan;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * DTO con información del plan de suscripción actual de una empresa
 * y el uso actual contra los límites del plan.
 *
 * Usado por PlanController (GET /api/owner/companies/{companyId}/plan).
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PlanLimitsDTO {

    /** Plan de suscripción activo. */
    private SubscriptionPlan plan;

    /**
     * Máximo de profesionales permitidos por el plan.
     * Integer.MAX_VALUE representa "ilimitado".
     */
    private int maxProfessionals;

    /** Profesionales activos actualmente en la empresa. */
    private int currentProfessionals;

    /**
     * Máximo de turnos por mes permitidos por el plan.
     * Integer.MAX_VALUE representa "ilimitado".
     */
    private int maxMonthlyAppointments;

    /** Turnos creados en el mes calendario actual. */
    private int currentMonthlyAppointments;

    /** Si se puede agregar un profesional más sin exceder el límite. */
    private boolean canAddProfessional;

    /** Si se puede crear un turno más sin exceder el límite mensual. */
    private boolean canCreateAppointment;
}
