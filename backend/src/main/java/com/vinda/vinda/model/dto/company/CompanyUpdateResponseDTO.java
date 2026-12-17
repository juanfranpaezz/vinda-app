package com.vinda.vinda.model.dto.company;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * DTO de respuesta para novedades del muro de empresa.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class CompanyUpdateResponseDTO {
    private Long id;
    private String title;
    private String content;
    private String imageUrl;
    private String postedByName;
    private Boolean isPublished;
    private LocalDateTime publishedAt;
    private LocalDateTime createdAt;
    /** CTA opcional (Fase 7C). */
    private String ctaLabel;
    private String ctaType;
    private String ctaUrl;
}
