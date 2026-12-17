package com.vinda.vinda.model.dto.membership;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDate;
import java.time.LocalDateTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ClientMembershipResponseDTO {

    private Long id;
    private Long companyId;
    private String companyName;
    private Long clientId;
    private String clientName;
    private String clientEmail;
    private Long planId;
    private String planName;
    private String planDescription;
    private Integer planDurationDays;
    private String status;
    private LocalDate startDate;
    private LocalDate endDate;
    /** QR code token — solo se expone al cliente titular o al owner de la empresa. */
    private String qrCode;
    private String notes;
    private LocalDateTime createdAt;
}
