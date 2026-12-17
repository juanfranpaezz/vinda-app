package com.vinda.vinda.model.dto.fixedclass;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.vinda.vinda.model.enums.EnrollmentStatus;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class FixedClassEnrollmentResponseDTO {

    private Long id;
    private Long clientId;
    private String clientName;
    private Long companyId;
    private Long scheduleSetId;
    private String scheduleSetName;

    @JsonFormat(pattern = "yyyy-MM-dd")
    private LocalDate periodStart;

    @JsonFormat(pattern = "yyyy-MM-dd")
    private LocalDate periodEnd;

    private EnrollmentStatus status;
    private Boolean isPaid;
    private Boolean autoRenew;
    private BigDecimal paidAmount;
    private String currency;

    private Integer sessionsInPeriod;
    private Integer sessionsRemaining;

    @JsonFormat(pattern = "yyyy-MM-dd'T'HH:mm:ss")
    private LocalDateTime createdAt;
}
