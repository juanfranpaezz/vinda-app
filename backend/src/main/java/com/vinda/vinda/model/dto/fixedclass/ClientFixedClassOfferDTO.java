package com.vinda.vinda.model.dto.fixedclass;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

/**
 * DTO para mostrar una clase fija disponible para inscripción (vista cliente).
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ClientFixedClassOfferDTO {

    private Long scheduleSetId;
    private String scheduleSetName;
    private String description;
    private Long companyId;
    private String professionalName;
    private BigDecimal fixedClassMonthlyPrice;
    private String fixedClassCurrency;
    private Boolean fixedClassTrialEnabled;
}
