package com.vinda.vinda.model.dto.availability;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * DTO para appointments AVAILABLE pre-creados.
 * Representa turnos ya persistidos con sala/profesional asignados.
 * 
 * Usado en el modelo "viejo" donde los appointments se crean con anticipación
 * y el cliente reserva uno existente.
 * 
 * @author VINDA Team
 * @since V1.0
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class AvailableAppointmentDTO {
    
    /**
     * ID del appointment pre-creado
     */
    private Long appointmentId;
    
    /**
     * ID del profesional asignado
     */
    private Long professionalId;
    
    /**
     * Nombre completo del profesional
     */
    private String professionalName;
    
    /**
     * ID de la sucursal
     */
    private Long branchId;
    
    /**
     * Nombre de la sucursal
     */
    private String branchName;
    
    /**
     * Dirección de la sucursal
     */
    private String branchAddress;
    
    /**
     * ID de la sala asignada
     */
    private Long roomId;
    
    /**
     * Nombre de la sala
     */
    private String roomName;
    
    /**
     * Fecha y hora de inicio
     */
    private LocalDateTime startAt;
    
    /**
     * Fecha y hora de fin
     */
    private LocalDateTime endAt;
    
    /**
     * Capacidad disponible (maxCapacity - currentParticipants)
     */
    private Integer availableCapacity;
    
    /**
     * Capacidad máxima del appointment
     */
    private Integer maxCapacity;
    
    /**
     * Modalidad del turno (PRESENCIAL, VIRTUAL, HIBRIDO)
     */
    private String modality;
    
    /**
     * Duración en minutos
     */
    private Integer durationMinutes;
    
    /**
     * ID del servicio
     */
    private Long serviceId;
    
    /**
     * Nombre del servicio
     */
    private String serviceName;

    // ==================== CONFIGURACIÓN DE EMERGENCIA DE LA EMPRESA (V1.1) ====================
    // Estos campos vienen de Company + StrikePolicy y permiten al frontend detectar emergencias.

    /**
     * Si la empresa permite reservas de emergencia.
     * NULL = no configura (no hay empresa asociada o no tiene la configuración).
     */
    private Boolean allowEmergencyBooking;

    /**
     * Sobrecosto que se aplica a turnos de emergencia.
     */
    private BigDecimal emergencySurcharge;

    /**
     * Si los turnos de emergencia se aprueban automáticamente.
     */
    private Boolean emergencyAutoApprove;

    /**
     * Horas mínimas de anticipación para cancelar sin strike.
     * También define la ventana de "emergencia" (reservar dentro de este plazo = emergencia).
     * NULL = sin restricción de plazo.
     */
    private Integer minHoursBeforeCancel;

    /**
     * IANA timezone of the branch where this appointment takes place.
     * The startAt/endAt fields above are the LOCAL wall-clock time in this timezone (Branch.timezone).
     * Frontend renders dual ("15:00 BA = 13:00 NY") when this differs from the browser TZ.
     * NULL only when branch.timezone was never persisted — frontend falls back to AR.
     * Critical for V1.0 Laura: international clients (USA, Spain, Mexico) booking remote sessions.
     */
    private String branchTimezone;
}

