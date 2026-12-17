package com.vinda.vinda.model.dto.absence;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Body para rechazar una solicitud de ausencia.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class RejectAbsenceRequestDTO {

    /** Motivo del rechazo (opcional). */
    private String rejectionReason;
}
