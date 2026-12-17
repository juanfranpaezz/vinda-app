package com.vinda.vinda.model.dto.account;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * Response for POST /api/account/delete-request.
 * Communicates the scheduled hard-delete date (now + 30 days) to the frontend
 * so the UI can show the grace-period countdown banner.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class DeleteRequestResponseDTO {

    /** ISO-8601 timestamp when the deletion was requested. */
    private LocalDateTime requestedAt;

    /** ISO-8601 timestamp when the hard delete will execute (requestedAt + 30 days). */
    private LocalDateTime scheduledDeleteAt;

    /** Human-readable message to display to the user. */
    private String message;
}
