package com.vinda.vinda.model.dto.appointment;

import com.vinda.vinda.model.enums.Weekday;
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
 * DTO para generar appointments masivamente.
 * 
 * Este DTO reemplaza la creación de templates complejos.
 * Los appointments se crean directamente con status=AVAILABLE.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class GenerateAppointmentsDTO {
    
    /**
     * IDs de los profesionales a asignar a estos turnos.
     * Se creará un appointment por cada profesional en cada slot.
     * 
     * Puede ser vacío o null para empresas de alquiler de espacios (minProfessionalsRequired=0).
     * En ese caso se crea un appointment por slot sin profesional asignado.
     */
    private List<Long> professionalIds;
    
    /**
     * Días de la semana en los que generar turnos.
     * Ejemplo: [MONDAY, TUESDAY, WEDNESDAY, THURSDAY, FRIDAY]
     */
    @NotNull(message = "Debe especificar días de la semana")
    private List<Weekday> daysOfWeek;
    
    /**
     * Hora de inicio del bloque de turnos.
     * Ejemplo: "09:00"
     */
    @NotNull(message = "La hora de inicio es obligatoria")
    private LocalTime startTime;
    
    /**
     * Hora de fin del bloque de turnos.
     * Ejemplo: "18:00"
     */
    @NotNull(message = "La hora de fin es obligatoria")
    private LocalTime endTime;
    
    /**
     * Duración de cada slot/turno en minutos.
     * Ejemplo: 45 (genera turnos de 45 minutos)
     */
    @NotNull(message = "La duración del slot es obligatoria")
    @Min(value = 5, message = "La duración mínima es 5 minutos")
    @Max(value = 480, message = "La duración máxima es 480 minutos (8 horas)")
    private Integer slotDurationMinutes;
    
    /**
     * Si se deben incluir descansos entre turnos.
     * Por defecto: false
     */
    @Builder.Default
    private Boolean hasBreaks = false;
    
    /**
     * Duración de los descansos entre turnos en minutos.
     * Solo se usa si hasBreaks = true.
     * Ejemplo: 15 (15 minutos de descanso entre cada turno)
     * Puede ser null o 0 si no hay descansos.
     */
    @Min(value = 0, message = "La duración del descanso no puede ser negativa")
    @Max(value = 60, message = "La duración máxima del descanso es 60 minutos")
    @Builder.Default
    private Integer breakDurationMinutes = 0;
    
    /**
     * Fecha desde la cual generar turnos.
     */
    @NotNull(message = "La fecha de inicio es obligatoria")
    private LocalDate validFrom;
    
    /**
     * Fecha hasta la cual generar turnos.
     */
    @NotNull(message = "La fecha de fin es obligatoria")
    private LocalDate validUntil;
    
    /**
     * ID del lote para agrupar appointments creados en la misma operación.
     * Permite eliminar en masa posteriormente.
     */
    private String batchId;
    
    /**
     * Nombre descriptivo del lote.
     */
    private String batchName;
    
    /**
     * Capacidad máxima de participantes por turno.
     * Default: 1 (turno individual)
     */
    @NotNull(message = "La capacidad es obligatoria")
    @Min(value = 1, message = "La capacidad mínima es 1")
    @Max(value = 100, message = "La capacidad máxima es 100")
    @Builder.Default
    private Integer capacity = 1;
    
    /**
     * ID del servicio requerido para estos turnos (V17).
     * 
     * Nullable: Si es null, cualquier profesional puede tomar el turno.
     * Si tiene valor, solo profesionales con ese servicio asignado pueden tomar el turno.
     * 
     * Ejemplo: serviceId=5 (solo profesionales con "Consulta Inicial")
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

