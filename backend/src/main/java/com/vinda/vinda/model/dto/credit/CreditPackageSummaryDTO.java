package com.vinda.vinda.model.dto.credit;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

/**
 * Vista resumida de un paquete de créditos para listados y perfil público.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class CreditPackageSummaryDTO {

    private Long id;
    private String name;
    private String description;
    private Integer totalCredits;
    private BigDecimal price;
    private String currency;
    private Integer validityDays;
    private Integer coveredServicesCount;
}
