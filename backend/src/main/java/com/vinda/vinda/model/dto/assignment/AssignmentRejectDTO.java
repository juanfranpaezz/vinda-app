package com.vinda.vinda.model.dto.assignment;

import jakarta.validation.constraints.NotBlank;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * DTO para rechazar una asignación.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class AssignmentRejectDTO {

    @NotBlank(message = "Rejection reason is required")
    private String reason;
}

