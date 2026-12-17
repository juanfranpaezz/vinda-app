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
public class LoyaltyCardResponseDTO {

    private Long id;
    private Long companyId;
    private String companyName;

    private Long clientId;
    private String clientName;
    private String clientEmail;

    private Long loyaltyProgramId;
    private Integer requiredStamps;
    private String rewardDescription;

    private Integer currentStamps;
    private Boolean completed;
    private LocalDateTime completedAt;

    /** Código de 6 chars alfanumérico. Solo visible cuando completed=true. */
    private String redemptionCode;
    private Boolean redeemed;
    private LocalDateTime redeemedAt;

    /** Fecha de expiración del código. Null si no hay vencimiento. */
    private LocalDateTime expiresAt;

    private LocalDateTime createdAt;
}
