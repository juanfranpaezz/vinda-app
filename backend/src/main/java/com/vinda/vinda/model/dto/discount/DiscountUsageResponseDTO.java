package com.vinda.vinda.model.dto.discount;

import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/** Usage record returned in admin "ver usos" detail. */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class DiscountUsageResponseDTO {

    private Long id;
    private Long companyId;
    private String companyName;
    private BigDecimal originalAmount;
    private BigDecimal discountAppliedAmount;
    private BigDecimal finalAmount;
    private LocalDateTime usedAt;
}
