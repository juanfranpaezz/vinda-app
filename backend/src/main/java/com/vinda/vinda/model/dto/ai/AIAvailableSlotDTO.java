package com.vinda.vinda.model.dto.ai;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * DTO for an available appointment slot, returned to the AI receptionist.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class AIAvailableSlotDTO {

    private Long appointmentId;
    private LocalDateTime startAt;
    private LocalDateTime endAt;
    private String professionalName;
    private String branchName;
    private String branchAddress;
    private Integer availableCapacity;
    private String serviceName;
    private Integer durationMinutes;
}
