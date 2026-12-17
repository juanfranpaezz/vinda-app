package com.vinda.vinda.model.dto.dynamicslots;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class EnableDynamicSlotsRequestDTO {
    private Integer bufferMinutesBetweenAppointments;
    private Boolean confirmed;
}
