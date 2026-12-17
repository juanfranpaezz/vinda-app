package com.vinda.vinda.model.dto.company;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * Item del feed agregado de novedades para el cliente (Fase 7B).
 * Incluye datos de la empresa para mostrar "Empresa X" en cada tarjeta.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class FeedUpdateDTO {
    private Long id;
    private Long companyId;
    private String companyName;
    private String title;
    private String content;
    private String imageUrl;
    private String postedByName;
    private LocalDateTime publishedAt;
    /** CTA opcional (Fase 7C). */
    private String ctaLabel;
    private String ctaType;
    private String ctaUrl;
}
