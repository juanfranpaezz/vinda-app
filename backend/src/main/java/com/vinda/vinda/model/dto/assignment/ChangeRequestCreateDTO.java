package com.vinda.vinda.model.dto.assignment;

import com.vinda.vinda.model.enums.AssignmentChangeType;
import com.vinda.vinda.model.enums.Weekday;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalTime;

/**
 * DTO para solicitar cambio en asignación.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ChangeRequestCreateDTO {

    @NotNull(message = "Change type is required")
    private AssignmentChangeType changeType;

    @NotBlank(message = "Request reason is required")
    private String requestReason;

    // Campos opcionales para MODIFY_TIME
    private Weekday proposedWeekday;

    private LocalTime proposedStartTime;

    private LocalTime proposedEndTime;
}

