package com.vinda.vinda.model.entity;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.Filter;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.LocalDateTime;

/**
 * Novedad/actualización publicada por una empresa en su muro público.
 *
 * Solo usuarios con rol OWNER de la empresa pueden crear, editar y publicar.
 * Las novedades son visibles públicamente una vez publicadas (is_published = true).
 * Al publicar se notifica a todos los usuarios que tienen la empresa en favoritos.
 */
@Entity
@Table(
    name = "company_updates",
    indexes = {
        @Index(name = "idx_cu_company_pub", columnList = "company_id, is_published, published_at"),
        @Index(name = "idx_cu_company", columnList = "company_id")
    }
)
@Filter(name = "tenantFilter", condition = "company_id = :companyId")
@Getter
@Setter
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
@ToString(exclude = {"company", "postedBy"})
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class CompanyUpdate {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @EqualsAndHashCode.Include
    private Long id;

    /**
     * Empresa dueña de la novedad.
     */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "company_id", nullable = false)
    private Company company;

    /**
     * Título de la novedad (obligatorio).
     */
    @Column(name = "title", nullable = false, length = 255)
    private String title;

    /**
     * Contenido/cuerpo de la novedad (obligatorio).
     */
    @Column(name = "content", nullable = false, columnDefinition = "TEXT")
    private String content;

    /**
     * URL de imagen opcional para enriquecer la novedad.
     */
    @Column(name = "image_url", length = 500)
    private String imageUrl;

    /**
     * CTA opcional (Fase 7C): texto del botón de acción.
     * Si es null o vacío, no se muestra botón.
     */
    @Column(name = "cta_label", length = 100)
    private String ctaLabel;

    /**
     * Tipo de destino del CTA: BOOKING (reservar turno), SERVICES (ver servicios/empresa), CUSTOM_URL (usar ctaUrl).
     */
    @Column(name = "cta_type", length = 20)
    private String ctaType;

    /**
     * URL personalizada cuando ctaType = CUSTOM_URL.
     */
    @Column(name = "cta_url", length = 500)
    private String ctaUrl;

    /**
     * Usuario (owner) que creó la novedad.
     */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "posted_by_user_id", nullable = false)
    private UserAccount postedBy;

    /**
     * Indica si la novedad está publicada y visible al público.
     * FALSE = borrador (solo visible para el owner).
     */
    @Column(name = "is_published", nullable = false)
    @Builder.Default
    private Boolean isPublished = false;

    /**
     * Fecha y hora en que se publicó.
     * NULL si todavía es un borrador.
     */
    @Column(name = "published_at")
    private LocalDateTime publishedAt;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;
}
