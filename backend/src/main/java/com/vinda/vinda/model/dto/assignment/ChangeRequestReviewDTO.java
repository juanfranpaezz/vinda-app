package com.vinda.vinda.model.dto.assignment;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * DTO para aprobar/rechazar solicitud de cambio.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ChangeRequestReviewDTO {

    private String responseReason; // Opcional para approve, recomendado para reject
}

