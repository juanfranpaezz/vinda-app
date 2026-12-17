package com.vinda.vinda.model.dto.schedule;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDate;

/**
 * DTO para eliminación masiva de horarios.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class RoomScheduleBulkDeleteDTO {
    
    private LocalDate startDate;
    private LocalDate endDate;
    private String reason;
}

