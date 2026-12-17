package com.vinda.vinda.model.dto.owner;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDate;
import java.util.List;

/**
 * Top-level response for the owner day agenda endpoint.
 * Contains all booked appointments for the requested date, grouped by professional.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class OwnerDayAgendaDTO {

    private LocalDate date;

    /** Total booked appointments for this day (excludes AVAILABLE and CANCELLED). */
    private int totalAppointments;

    /** Appointments grouped by professional. Orphaned appointments are in a group with null professionalId. */
    private List<ProfessionalDayGroupDTO> groups;
}
