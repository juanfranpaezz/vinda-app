package com.vinda.vinda.model.dto.discount;

import com.vinda.vinda.model.enums.DiscountType;
import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/** Read-only view of a discount code returned to admin. */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class DiscountCodeResponseDTO {

    private Long id;
    private String code;
    private DiscountType type;
    private BigDecimal amount;
    private LocalDate validFrom;
    private LocalDate validUntil;
    private Integer maxUses;
    private int currentUses;
    private boolean active;
    /**
     * Comma-separated plan restriction, e.g. "ESENCIAL,ASISTENTE". Null = all plans.
     * Mirrors DiscountCode.applicablePlans — visible to admin in list view.
     */
    private String applicablePlans;
    private String description;
    private String createdByEmail;
    private LocalDateTime createdAt;
}
