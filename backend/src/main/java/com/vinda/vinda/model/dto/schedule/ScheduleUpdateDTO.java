package com.vinda.vinda.model.dto.schedule;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class ScheduleUpdateDTO {
    
    @NotNull(message = "La lista de bloques es obligatoria")
    @Valid
    private List<ScheduleBlockDTO> blocks;
}

