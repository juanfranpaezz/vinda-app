package com.vinda.vinda.model.dto.fixedclass;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * DTO para listar conjuntos de horarios con clase fija (selector owner).
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class ScheduleSetOptionDTO {
    private Long id;
    private String name;
    private String professionalName;
    private java.math.BigDecimal monthlyPrice;
    private String currency;
    private Integer maxCapacity;
    private Boolean isGroup;
}
