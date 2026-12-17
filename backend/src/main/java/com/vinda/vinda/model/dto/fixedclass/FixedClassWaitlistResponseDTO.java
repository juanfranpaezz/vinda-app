package com.vinda.vinda.model.dto.fixedclass;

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
public class FixedClassWaitlistResponseDTO {

    private Long id;
    private Long userId;
    private String clientName;
    private Long scheduleSetId;
    private String scheduleSetName;

    @JsonFormat(pattern = "yyyy-MM-dd")
    private LocalDate desiredPeriodStart;

    private Boolean isActive;

    @JsonFormat(pattern = "yyyy-MM-dd'T'HH:mm:ss")
    private LocalDateTime notifiedAt;

    @JsonFormat(pattern = "yyyy-MM-dd'T'HH:mm:ss")
    private LocalDateTime createdAt;
}
