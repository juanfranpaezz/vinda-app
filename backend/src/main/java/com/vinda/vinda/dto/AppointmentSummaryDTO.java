package com.vinda.vinda.dto;

import com.vinda.vinda.model.enums.AppointmentStatus;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;

/**
 * DTO para resumir información de un turno (Appointment).
 * Usado en vistas de resumen de horarios.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AppointmentSummaryDTO {
    
    private Long id;
    
    private LocalDateTime startAt;
    private LocalDateTime endAt;
    
    /**
     * V14: Campos adicionales para compatibilidad con frontend
     */
    private LocalDate date;        // yyyy-MM-dd
    private LocalTime startTime;   // HH:mm:ss
    private LocalTime endTime;     // HH:mm:ss
    
    /**
     * Estado del turno.
     */
    private AppointmentStatus status;
    
    /**
     * Información del profesional.
     */
    private Long professionalId;
    private String professionalName; // Primer profesional (legacy, para compatibilidad)
    
    /**
     * Lista de nombres de todos los profesionales asignados a este appointment.
     * NUEVO: Útil para appointments de sala con múltiples profesionales.
     * Si no hay profesionales asignados, será null o lista vacía.
     */
    private List<String> assignedProfessionalNames;
    
    /**
     * Información del cliente.
     */
    private Long clientId;
    private String clientName;
    private String clientEmail;
    
    /**
     * Información del servicio.
     */
    private String serviceName;
    
    /**
     * Información de la sala/room.
     */
    private Long roomId;
    private String roomName;
    
    /**
     * V14: Información de la sucursal (branch).
     */
    private Long branchId;
    private String branchName;
    
    /**
     * Modalidad del turno (PRESENCIAL, VIRTUAL).
     */
    private String modality;
    
    /**
     * Notas adicionales del turno.
     */
    private String notes;
}

