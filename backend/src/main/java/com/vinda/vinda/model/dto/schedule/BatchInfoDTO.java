package com.vinda.vinda.model.dto.schedule;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.vinda.vinda.model.enums.Weekday;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;

/**
 * DTO para mostrar información completa de un batch de horarios.
 * Incluye todas las características usadas para crear los appointments.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class BatchInfoDTO {
    
    /**
     * ID del batch (UUID).
     */
    private String batchId;
    
    /**
     * Nombre descriptivo del batch.
     */
    private String batchName;
    
    /**
     * Fecha de creación del batch.
     */
    @JsonFormat(pattern = "yyyy-MM-dd'T'HH:mm:ss")
    private LocalDateTime batchCreatedAt;
    
    /**
     * Duración de cada turno en minutos.
     */
    private Integer slotDurationMinutes;
    
    /**
     * Duración del descanso entre turnos en minutos (si aplica).
     */
    private Integer breakDurationMinutes;
    
    /**
     * Hora de inicio del horario de trabajo.
     */
    @JsonFormat(pattern = "HH:mm")
    private LocalTime startTime;
    
    /**
     * Hora de fin del horario de trabajo.
     */
    @JsonFormat(pattern = "HH:mm")
    private LocalTime endTime;
    
    /**
     * Días de la semana donde aplica este batch.
     */
    private List<Weekday> daysOfWeek;
    
    /**
     * Fecha desde la cual es válido.
     */
    @JsonFormat(pattern = "yyyy-MM-dd")
    private LocalDate validFrom;
    
    /**
     * Fecha hasta la cual es válido.
     */
    @JsonFormat(pattern = "yyyy-MM-dd")
    private LocalDate validUntil;
    
    /**
     * IDs de los profesionales asignados.
     */
    private List<Long> assignedProfessionalIds;
    
    /**
     * Nombres de los profesionales asignados.
     */
    private List<String> assignedProfessionalNames;
    
    /**
     * Cantidad total de appointments generados en este batch.
     */
    private Integer totalAppointments;
    
    /**
     * Cantidad de appointments disponibles (AVAILABLE).
     */
    private Integer availableAppointments;
    
    /**
     * Cantidad de appointments reservados (CONFIRMED, PENDING, etc).
     */
    private Integer bookedAppointments;
    
    /**
     * ID de la sala.
     */
    private Long roomId;
    
    /**
     * Nombre de la sala.
     */
    private String roomName;
}

