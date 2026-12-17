package com.vinda.vinda.model.dto.appointment;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * DTO que representa la decisión del usuario para un profesional con conflictos.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ProfessionalDecisionDTO {
    
    /**
     * Acción a realizar: "reasignar", "reasignar_y_eliminar_turnos", "no_asignar".
     * - "reasignar": Reasignar solo horarios disponibles (sin reservas)
     * - "reasignar_y_eliminar_turnos": Reasignar y también eliminar turnos que quedarían sin profesionales
     * - "no_asignar": No asignar este profesional a la nueva sala
     */
    private String action;
    
    /**
     * IDs de appointments a eliminar (solo para action="reasignar").
     */
    private List<Long> appointmentsToDelete;
    
    /**
     * Horarios nuevos a crear (solo los que NO tienen conflicto con reservas).
     */
    private List<AppointmentToCreateDTO> appointmentsToCreate;
    
    /**
     * Horarios que NO se pueden crear (tienen conflicto con reservas).
     */
    private List<BlockedAppointmentDTO> appointmentsBlocked;
}

