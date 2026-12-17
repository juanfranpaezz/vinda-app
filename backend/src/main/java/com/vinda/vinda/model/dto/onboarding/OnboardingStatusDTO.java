package com.vinda.vinda.model.dto.onboarding;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * DTO que representa el estado de onboarding de una empresa.
 * Cada flag se computa en tiempo real desde la base de datos (sin estado persistido).
 *
 * @since MIS-001
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class OnboardingStatusDTO {

    /** Siempre true si el owner llega a este endpoint. */
    private boolean companyCreated;

    /** True si la empresa tiene al menos una sucursal registrada. */
    private boolean branchCreated;

    /** True si la empresa tiene al menos un servicio activo. */
    private boolean serviceCreated;

    /** True si hay al menos un profesional activo asignado a la empresa. */
    private boolean professionalAdded;

    /** True si hay al menos un bloque de horario configurado para esta empresa. */
    private boolean scheduleConfigured;

    /** True si existe al menos un turno (appointment) registrado para esta empresa. */
    private boolean firstSlotCreated;
}
