package com.vinda.vinda.model.dto.coordination;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalTime;
import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class OvSlotDTO {
    private LocalTime startTime;
    private LocalTime endTime;
    private String status;
    private int conflictCount;
    private List<SlConflictDTO> conflicts;
}
