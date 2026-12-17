package com.vinda.vinda.model.dto.rating;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;
import java.util.Map;

/**
 * Estadísticas de reviews para el panel de admin.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AdminReviewStatsDTO {

    /** Total de reviews en la plataforma. */
    private long totalReviews;

    /** Total de reviews flaggeados. */
    private long flaggedReviews;

    /** Promedio global de la plataforma. */
    private Double globalAverage;

    /** Estadísticas por empresa. */
    private List<CompanyReviewStats> byCompany;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class CompanyReviewStats {
        private Long companyId;
        private String companyName;
        private long totalReviews;
        private Double averageRating;
        /** Distribución: key=estrellas (1-5), value=cantidad. */
        private Map<Integer, Long> distribution;
    }
}
