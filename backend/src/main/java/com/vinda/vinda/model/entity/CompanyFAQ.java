package com.vinda.vinda.model.entity;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.Filter;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.LocalDateTime;

/**
 * Pregunta frecuente (FAQ) publicada por una empresa en su muro público.
 *
 * El owner puede crear, editar, reordenar y activar/desactivar FAQs.
 * Solo las FAQs activas (is_active = true) son visibles al público.
 */
@Entity
@Table(
    name = "company_faqs",
    indexes = {
        @Index(name = "idx_faq_company_active", columnList = "company_id, is_active, display_order"),
        @Index(name = "idx_faq_company", columnList = "company_id")
    }
)
@Filter(name = "tenantFilter", condition = "company_id = :companyId")
@Getter
@Setter
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
@ToString(exclude = {"company"})
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class CompanyFAQ {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @EqualsAndHashCode.Include
    private Long id;

    /**
     * Empresa dueña de la FAQ.
     */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "company_id", nullable = false)
    private Company company;

    /**
     * Pregunta visible al público.
     */
    @Column(name = "question", nullable = false, length = 500)
    private String question;

    /**
     * Respuesta visible al público.
     */
    @Column(name = "answer", nullable = false, columnDefinition = "TEXT")
    private String answer;

    /**
     * Orden de aparición en el muro (menor = más arriba).
     * Default: 0
     */
    @Column(name = "display_order", nullable = false)
    @Builder.Default
    private Integer displayOrder = 0;

    /**
     * Indica si la FAQ está activa y visible al público.
     * FALSE = oculta (solo el owner la ve).
     */
    @Column(name = "is_active", nullable = false)
    @Builder.Default
    private Boolean isActive = true;

    /**
     * Veces que un visitante expandió esta pregunta (para ordenar por popularidad).
     */
    @Column(name = "view_count", nullable = false)
    @Builder.Default
    private Long viewCount = 0L;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;
}
