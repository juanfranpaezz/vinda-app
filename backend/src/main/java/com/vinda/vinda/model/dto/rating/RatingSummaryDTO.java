package com.vinda.vinda.model.dto.rating;

import lombok.Builder;
import lombok.Data;

import java.util.List;

/**
 * Resumen de calificaciones para mostrar en perfiles públicos.
 *
 * Regla de umbral:
 *  - Si totalCount < MIN_RATINGS_TO_SHOW (3), averages se ocultan (null)
 *    para evitar distorsión de un único rating.
 *  - El frontend mostrará "Nuevo" en lugar de estrellas en ese caso.
 */
@Data
@Builder
public class RatingSummaryDTO {

    public static final int MIN_RATINGS_TO_SHOW = 3;

    /** Promedio de rating del profesional (null si < MIN_RATINGS_TO_SHOW). */
    private Double professionalAverage;

    /** Promedio de rating de la sucursal. */
    private Double branchAverage;

    /** Promedio de rating del servicio. */
    private Double serviceAverage;

    /** Cantidad total de calificaciones para esta dimensión. */
    private Long totalCount;

    /** Indica si hay suficientes ratings para mostrar promedios. */
    private Boolean hasEnoughRatings;

    /** Últimas reseñas con comentario (anónimas, máx. 5). */
    private List<RatingResponseDTO> recentReviews;
}
