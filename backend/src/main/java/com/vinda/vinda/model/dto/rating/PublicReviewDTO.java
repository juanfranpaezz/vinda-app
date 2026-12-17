package com.vinda.vinda.model.dto.rating;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * Review público para landing page y perfil de empresa.
 * Diseñado para ser consumido sin auth.
 * Nunca expone nombre completo del cliente.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PublicReviewDTO {

    private Long id;

    /** Nombre anonimizado: "Juan P." */
    private String clientDisplayName;

    /** Puntuación general (promedio de las dimensiones no nulas). */
    private double stars;

    private String reviewText;

    /** true = reserva verificada en VINDA — badge "Reserva Verificada". */
    private boolean verified;

    /** Individual branch rating (nullable — client may not have rated the branch). */
    private Integer branchRating;

    private String serviceName;
    private String companyName;
    private LocalDateTime createdAt;
}
