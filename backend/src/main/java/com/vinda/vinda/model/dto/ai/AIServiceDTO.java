package com.vinda.vinda.model.dto.ai;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

/**
 * DTO for a service offered by a company, used by the AI receptionist.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class AIServiceDTO {

    private Long id;
    private String name;
    private String description;
    private Integer durationMinutes;
    private BigDecimal price;
    private Integer maxCapacity;
    private Boolean isGroup;
}
