package com.vinda.vinda.model.dto.fixedclass;

import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class CreateFixedClassEnrollmentRequestDTO {

    @NotNull(message = "El conjunto de horarios es obligatorio")
    private Long scheduleSetId;

    private Boolean autoRenew;

    /** Si es true, se marca como clase de prueba (gratuita, máx 1/año/servicio). */
    private Boolean isTrial;
}
