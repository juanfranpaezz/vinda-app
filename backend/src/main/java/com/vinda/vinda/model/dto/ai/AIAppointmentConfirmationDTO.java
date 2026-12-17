package com.vinda.vinda.model.dto.ai;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * Confirmation DTO returned after creating an appointment through the AI receptionist.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class AIAppointmentConfirmationDTO {

    private Long appointmentId;
    private LocalDateTime startAt;
    private LocalDateTime endAt;
    private String serviceName;
    private String professionalName;
    private String branchName;
    private String branchAddress;
    private String clientName;
    private String status;
    private String confirmationMessage;
}
