package com.vinda.vinda.model.dto.rating;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * Rating enriquecido para la vista del owner.
 * Incluye contexto (profesional, sucursal, servicio, cliente anonimizado).
 * Owner puede ver pero NO modificar reviews.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class OwnerRatingDTO {

    private Long id;
    private Long appointmentId;

    private Integer professionalRating;
    private Integer branchRating;
    private Integer serviceRating;
    private String comment;
    private String reviewText;
    private LocalDateTime createdAt;

    /** true = reserva verificada en VINDA. */
    private boolean verified;

    /** Nombre anonimizado del cliente ("Juan P."). */
    private String clientDisplayName;

    private String professionalName;
    private String branchName;
    private String serviceName;
}
