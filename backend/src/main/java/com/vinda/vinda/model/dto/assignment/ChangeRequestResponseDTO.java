package com.vinda.vinda.model.dto.assignment;

import com.vinda.vinda.model.enums.AssignmentChangeType;
import com.vinda.vinda.model.enums.AssignmentChangeStatus;
import com.vinda.vinda.model.enums.Weekday;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.time.LocalTime;

/**
 * DTO para respuesta de solicitud de cambio.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ChangeRequestResponseDTO {

    private Long id;
    private Long assignmentId;
    private Long professionalId;
    private String professionalName;
    private String professionalEmail;
    private AssignmentChangeType changeType;
    private AssignmentChangeStatus status;
    private String requestReason;
    private Weekday proposedWeekday;
    private LocalTime proposedStartTime;
    private LocalTime proposedEndTime;
    private Long reviewedByUserId;
    private String reviewedByEmail;
    private String reviewedByName;
    private LocalDateTime reviewedAt;
    private String responseReason;
    private LocalDateTime createdAt;
    
    // Info de la sala para contexto
    private String roomName;
    private String branchName;
    private String companyName;
}

