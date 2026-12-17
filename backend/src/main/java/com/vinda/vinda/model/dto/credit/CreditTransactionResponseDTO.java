package com.vinda.vinda.model.dto.credit;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.vinda.vinda.model.enums.CreditTransactionType;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class CreditTransactionResponseDTO {

    private Long id;
    private Long clientCreditPackageId;
    private CreditTransactionType type;
    private Integer creditsAmount;
    private Integer balanceAfter;
    private Long appointmentId;
    private String description;

    @JsonFormat(pattern = "yyyy-MM-dd'T'HH:mm:ss")
    private LocalDateTime createdAt;
}
