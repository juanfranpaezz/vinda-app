package com.vinda.vinda.model.dto.scheduleset;

import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * DTO resumido para listar Schedule Sets en tarjetas.
 * Contiene solo información esencial sin los bloques completos.
 * 
 * @author Staff Engineer
 * @since 2026-01-05
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ScheduleSetSummaryDTO {
    
    private Long id;
    private String name;
    private String description;
    /** N-44: Difficulty/skill level. Nullable. */
    private String level;
    private String summary; // "Lun-Vie, 9:00-18:00 • 60 min"
    private Integer totalBlocks;
    
    @JsonFormat(pattern = "yyyy-MM-dd")
    private LocalDate validFrom;
    
    @JsonFormat(pattern = "yyyy-MM-dd")
    private LocalDate validUntil;
    
    private Boolean isActive;

    // Modalidades habilitadas
    private Boolean allowNormalBooking;
    private Boolean allowMembership;
    private Boolean allowFixedClass;
    
    @JsonFormat(pattern = "yyyy-MM-dd'T'HH:mm:ss")
    private LocalDateTime createdAt;
}

