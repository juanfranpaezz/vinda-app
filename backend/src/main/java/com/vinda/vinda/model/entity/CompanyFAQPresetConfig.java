package com.vinda.vinda.model.entity;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.Filter;

/**
 * Preferencias del owner sobre preguntas FAQ generadas por VINDA (presets).
 * Si no hay fila para un presetKey, el preset se muestra (hidden = false por defecto).
 */
@Entity
@Table(
    name = "company_faq_preset_configs",
    uniqueConstraints = @UniqueConstraint(columnNames = {"company_id", "preset_key"}),
    indexes = @Index(name = "idx_faq_preset_company", columnList = "company_id")
)
@Filter(name = "tenantFilter", condition = "company_id = :companyId")
@Getter
@Setter
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
@ToString(exclude = {"company"})
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class CompanyFAQPresetConfig {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @EqualsAndHashCode.Include
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "company_id", nullable = false)
    private Company company;

    @Column(name = "preset_key", nullable = false, length = 80)
    private String presetKey;

    @Column(name = "hidden", nullable = false)
    @Builder.Default
    private Boolean hidden = false;

    @Column(name = "view_count", nullable = false)
    @Builder.Default
    private Long viewCount = 0L;
}
