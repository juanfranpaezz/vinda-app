package com.vinda.vinda.model.dto.rating;

import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.AllArgsConstructor;

import java.time.LocalDateTime;

/**
 * Respuesta pública de una calificación.
 * NO expone datos completos del cliente (privacidad).
 * Usa nombre anonimizado ("Juan P.") para endpoints públicos.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class RatingResponseDTO {

    private Long id;
    private Long appointmentId;

    private Integer professionalRating;
    private Integer branchRating;
    private Integer serviceRating;

    private String comment;
    private String reviewText;

    /** Nombre anonimizado: "Juan P." — nunca el nombre completo. */
    private String clientDisplayName;

    /** true = reserva realizada a través de VINDA (badge "Reserva Verificada"). */
    private boolean verified;

    private LocalDateTime createdAt;
}
