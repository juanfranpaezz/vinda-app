package com.vinda.vinda.model.dto.client;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDate;
import java.time.LocalTime;

/**
 * DTO para un evento en la agenda del cliente.
 * Puede ser un turno confirmado o un evento personal.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ClientAgendaEventDTO {
    
    /**
     * ID del evento (appointment ID o custom event ID)
     */
    private Long id;
    
    /**
     * Título del evento
     */
    private String title;
    
    /**
     * Fecha del evento
     */
    private LocalDate date;
    
    /**
     * Hora de inicio
     */
    private LocalTime startTime;
    
    /**
     * Hora de fin
     */
    private LocalTime endTime;
    
    /**
     * Tipo de evento: "APPOINTMENT" | "CUSTOM_EVENT"
     */
    private String type;

    /**
     * Solo CUSTOM_EVENT: FIXED o FLEXIBLE.
     */
    private String priority;

    private String location;

    private String notes;

    /** Solo APPOINTMENT: inscripción clase fija. */
    private Long fixedClassEnrollmentId;

    /** Solo APPOINTMENT: consumo de crédito membresía. */
    private Long creditTransactionId;

    /** Solo APPOINTMENT: nombre de la empresa/negocio. */
    private String companyName;
}

