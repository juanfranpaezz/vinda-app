package com.vinda.vinda.model.dto.appointment;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Max;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

/**
 * DTO para crear un appointment único (fecha + hora específica).
 * 
 * A diferencia de GenerateAppointmentsDTO que crea patrones recurrentes,
 * este DTO crea UN SOLO appointment para una fecha puntual.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class SingleAppointmentDTO {
    
    /**
     * IDs de los profesionales a asignar.
     */
    @NotNull(message = "Debe especificar al menos un profesional")
    private List<Long> professionalIds;
    
    /**
     * Fecha específica del appointment.
     */
    @NotNull(message = "La fecha es obligatoria")
    private LocalDate date;
    
    /**
     * Hora de inicio.
     */
    @NotNull(message = "La hora de inicio es obligatoria")
    private LocalTime startTime;
    
    /**
     * Hora de fin.
     */
    @NotNull(message = "La hora de fin es obligatoria")
    private LocalTime endTime;
    
    /**
     * Capacidad máxima de participantes.
     * Default: 1 (turno individual)
     */
    @NotNull(message = "La capacidad es obligatoria")
    @Min(value = 1, message = "La capacidad mínima es 1")
    @Max(value = 100, message = "La capacidad máxima es 100")
    @Builder.Default
    private Integer capacity = 1;
    
    /**
     * ID del servicio requerido (V17).
     * Nullable: cualquier profesional puede tomar el turno.
     * 
     * @since V17 (2026-01-19)
     */
    private Long serviceId;
    
    /**
     * Si es true, elimina appointments AVAILABLE existentes que generen conflicto.
     * Default: false (solo preview, no elimina)
     */
    @Builder.Default
    private Boolean forceOverwrite = false;
    
    /**
     * Decisiones del usuario para resolver conflictos de profesionales.
     * Map: professionalId -> ProfessionalDecisionDTO
     * Solo se envía cuando el usuario ya resolvió los conflictos.
     */
    private java.util.Map<Long, ProfessionalDecisionDTO> professionalDecisions;
}

