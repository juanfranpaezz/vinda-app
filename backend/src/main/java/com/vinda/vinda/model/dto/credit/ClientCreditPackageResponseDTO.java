package com.vinda.vinda.model.dto.credit;

import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDate;
import java.time.LocalDateTime;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ClientCreditPackageResponseDTO {

    private Long id;
    private Long clientId;
    private String clientName;
    private Long companyId;
    private Long creditPackageId;
    private String creditPackageName;
    private Integer totalCredits;
    private Integer usedCredits;
    private Integer remainingCredits;

    @JsonFormat(pattern = "yyyy-MM-dd")
    private LocalDate purchaseDate;

    @JsonFormat(pattern = "yyyy-MM-dd")
    private LocalDate expirationDate;

    private Boolean isPaid;
    private Boolean isActive;
    private Boolean autoRenew;
    private Boolean isExpired;
    private Boolean isUsable;

    @JsonFormat(pattern = "yyyy-MM-dd'T'HH:mm:ss")
    private LocalDateTime createdAt;
}
