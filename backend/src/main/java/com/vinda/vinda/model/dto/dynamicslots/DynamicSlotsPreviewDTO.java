package com.vinda.vinda.model.dto.dynamicslots;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class DynamicSlotsPreviewDTO {
    private Long professionalId;
    private String professionalName;
    private long availableAppointmentsToDelete;
    private String message;
}
