package com.vinda.vinda.model.dto.calendar;

import com.vinda.vinda.model.enums.AppointmentStatus;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.List;

/**
 * DTO para vista de calendario de empresa.
 * 
 * Representa un turno en el calendario de una empresa,
 * mostrando información consolidada para dueños y supervisores.
 * 
 * Aplica Builder Pattern para construcción flexible.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class CompanyCalendarViewDTO {
    /**
     * ID del turno.
     */
    private Long appointmentId;

    /**
     * Fecha y hora de inicio.
     */
    private LocalDateTime startAt;

    /**
     * Fecha y hora de fin.
     */
    private LocalDateTime endAt;

    /**
     * Lista de nombres de profesionales participantes.
     */
    private List<String> professionalNames;

    /**
     * Lista de nombres de clientes participantes.
     */
    private List<String> clientNames;

    /**
     * ID de la sucursal.
     */
    private Long branchId;

    /**
     * Nombre de la sucursal.
     */
    private String branchName;

    /**
     * ID del salón.
     */
    private Long roomId;

    /**
     * Nombre del salón.
     */
    private String roomName;

    /**
     * Estado del turno.
     */
    private AppointmentStatus status;

    /**
     * Modalidad del turno (IN_PERSON, VIRTUAL).
     */
    private String modality;
}

