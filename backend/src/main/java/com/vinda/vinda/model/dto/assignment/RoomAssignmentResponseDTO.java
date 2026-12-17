package com.vinda.vinda.model.dto.assignment;

import com.vinda.vinda.model.enums.AssignmentStatus;
import com.vinda.vinda.model.enums.Weekday;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.time.LocalTime;

/**
 * DTO para respuesta de asignación.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class RoomAssignmentResponseDTO {

    private Long id;
    private Long roomId;
    private String roomName;
    private Long branchId;
    private String branchName;
    private Long companyId;
    private String companyName;
    private Long professionalId;
    private String professionalName;
    private String professionalEmail;
    private Weekday weekday;
    private LocalTime startTime;
    private LocalTime endTime;
    private AssignmentStatus status;
    private Boolean isActive;
    private Boolean autoSyncedToSchedule;
    private Long assignedByUserId;
    private String assignedByEmail;
    private String assignedByName;
    private LocalDateTime assignedAt;
    private LocalDateTime acceptedAt;
    private LocalDateTime rejectedAt;
    private String rejectionReason;
}

