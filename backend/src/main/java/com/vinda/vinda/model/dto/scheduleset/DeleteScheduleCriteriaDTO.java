package com.vinda.vinda.model.dto.scheduleset;

import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

/**
 * DTO para eliminación masiva de bloques con criterios flexibles.
 * Los criterios se evalúan con lógica OR.
 * 
 * @author Staff Engineer
 * @since 2026-01-05
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class DeleteScheduleCriteriaDTO {
    
    private Long professionalId;
    private Long companyId;
    
    // Criterios opcionales (OR logic)
    private List<Integer> weekdays; // [1, 3, 5] = Lun, Mié, Vie
    
    @JsonFormat(pattern = "HH:mm")
    private LocalTime specificStartTime; // Bloques que inicien a las 10:00
    
    @JsonFormat(pattern = "yyyy-MM-dd")
    private LocalDate dateFrom;
    
    @JsonFormat(pattern = "yyyy-MM-dd")
    private LocalDate dateUntil;
    
    private Long scheduleSetId; // Todos los bloques de un conjunto
    private String batchId; // Todos los bloques de un batch
}

