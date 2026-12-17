package com.vinda.vinda.model.dto.fixedclass;

import com.fasterxml.jackson.annotation.JsonFormat;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDate;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class FixedClassWaitlistRequestDTO {

    @NotNull(message = "El conjunto de horarios es obligatorio")
    private Long scheduleSetId;

    @JsonFormat(pattern = "yyyy-MM-dd")
    private LocalDate desiredPeriodStart;
}
