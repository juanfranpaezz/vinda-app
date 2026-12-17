package com.vinda.vinda.model.dto.calendar;

import com.vinda.vinda.model.enums.AppointmentStatus;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.List;

/**
 * DTO para eventos de calendario unificado.
 * 
 * Representa un turno en el calendario unificado de un profesional,
 * que puede ser tanto un turno donde actúa como profesional como uno donde actúa como cliente.
 * 
 * Aplica Builder Pattern para construcción flexible.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class UnifiedCalendarEventDTO {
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
     * Título del evento (para mostrar en el calendario).
     */
    private String title;

    /**
     * Tipo de evento: "PROFESSIONAL" o "CLIENT".
     * Indica si el profesional actúa como profesional o como cliente en este turno.
     */
    private String eventType;

    /**
     * ID de la empresa (si aplica).
     */
    private Long companyId;

    /**
     * Nombre de la empresa (si aplica).
     */
    private String companyName;

    /**
     * ID de la sucursal (si aplica).
     */
    private Long branchId;

    /**
     * Nombre de la sucursal (si aplica).
     */
    private String branchName;

    /**
     * ID del salón (si aplica).
     */
    private Long roomId;

    /**
     * Nombre del salón (si aplica).
     */
    private String roomName;

    /**
     * Lista de nombres de participantes.
     * Si eventType es "PROFESSIONAL": lista de clientes
     * Si eventType es "CLIENT": lista de profesionales
     */
    private List<String> participantNames;

    /**
     * Estado del turno.
     */
    private AppointmentStatus status;

    /**
     * Modalidad del turno (IN_PERSON, VIRTUAL).
     */
    private String modality;
}

