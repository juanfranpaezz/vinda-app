package com.vinda.vinda.dto;

import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * DTO para la solicitud de aceptación de invitación.
 * 
 * Incluye la preferencia del profesional sobre si permite que la empresa
 * gestione sus horarios de forma completa o requiere aprobación.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class AcceptInvitationRequestDTO {

    /**
     * Define si el profesional permite gestión completa de horarios por la empresa.
     * - TRUE: Permite que la empresa gestione horarios sin aprobación
     * - FALSE: Requiere aprobación para cada cambio de horario
     */
    @NotNull(message = "Debe especificar si permite la gestión completa de horarios")
    private Boolean allowsScheduleManagement;
}

