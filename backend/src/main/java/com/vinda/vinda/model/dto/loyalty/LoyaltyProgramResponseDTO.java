package com.vinda.vinda.model.dto.loyalty;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class LoyaltyProgramResponseDTO {

    private Long id;
    private Long companyId;
    private Integer requiredStamps;
    private String rewardDescription;
    private Integer expirationDays;
    private Boolean active;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
