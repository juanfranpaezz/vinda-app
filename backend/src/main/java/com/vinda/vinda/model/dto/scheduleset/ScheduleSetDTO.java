package com.vinda.vinda.model.dto.scheduleset;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.vinda.vinda.model.dto.schedule.ScheduleBlockDTO;
import com.vinda.vinda.model.enums.FixedClassPeriodStartMode;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * DTO completo para Schedule Set con todos sus bloques.
 * Usado para respuestas GET detalladas.
 * 
 * @author Staff Engineer
 * @since 2026-01-05
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ScheduleSetDTO {
    
    private Long id;
    private Long professionalId;
    private Long companyId;
    
    // Metadatos
    private String name;
    private String description;
    private Integer slotDurationMinutes;
    /** N-44: Difficulty/skill level (e.g. "Principiante", "Intermedio", "Avanzado"). Nullable. */
    private String level;
    
    // Validez
    @JsonFormat(pattern = "yyyy-MM-dd")
    private LocalDate validFrom;
    
    @JsonFormat(pattern = "yyyy-MM-dd")
    private LocalDate validUntil;
    
    // Recurrencia
    private String recurrenceType;
    private List<Integer> daysOfWeek;
    
    // Modalidades de reserva
    private Boolean allowNormalBooking;
    private Boolean allowMembership;
    private Boolean allowFixedClass;

    // Configuración clase fija
    private BigDecimal fixedClassMonthlyPrice;
    private String fixedClassCurrency;
    private FixedClassPeriodStartMode fixedClassPeriodStartMode;
    private Boolean fixedClassProratedLateJoin;
    private Integer fixedClassGracePeriodDays;
    private Boolean fixedClassTrialEnabled;

    // Estado
    private Boolean isActive;
    private String batchId;
    
    // Timestamps
    @JsonFormat(pattern = "yyyy-MM-dd'T'HH:mm:ss")
    private LocalDateTime createdAt;
    
    @JsonFormat(pattern = "yyyy-MM-dd'T'HH:mm:ss")
    private LocalDateTime updatedAt;
    
    // Bloques asociados
    private List<ScheduleBlockDTO> scheduleBlocks;
    
    // Campos calculados
    private Integer totalBlocks;
    private String summary; // "Lun-Jue, 8:00-14:00 • 45 min"
}

