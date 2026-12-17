package com.vinda.vinda.model.dto.owner;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * Groups agenda items under a single professional for the owner day agenda view.
 * A null professionalId / professionalName group collects orphaned appointments
 * (professional was removed after booking).
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ProfessionalDayGroupDTO {

    /** Null when the appointment has no professional assigned (orphaned). */
    private Long professionalId;

    /** Null for the "Sin profesional asignado" group. */
    private String professionalName;

    private int appointmentsCount;

    private List<AgendaAppointmentItemDTO> appointments;
}
