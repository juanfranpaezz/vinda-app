package com.vinda.vinda.model.entity;

import jakarta.persistence.*;
import lombok.*;
import com.vinda.vinda.utils.TimezoneUtils;
import org.hibernate.annotations.Filter;

import java.time.LocalDateTime;

/**
 * Configuración de feriados por empresa.
 *
 * Una empresa puede optar por:
 *  - Ignorar todos los feriados (considerHolidays = false) → ej: hospitales 24/7
 *  - Respetar feriados nacionales (considerHolidays = true, regionCode = null)
 *  - Respetar feriados nacionales + provinciales (regionCode definido)
 *
 * Las exclusiones (días en que SÍ quieren trabajar a pesar del feriado)
 * se almacenan en CompanyExcludedHoliday.
 */
@Entity
@Table(
    name = "company_holiday_config",
    uniqueConstraints = @UniqueConstraint(
        name = "uq_holiday_config_company",
        columnNames = "company_id"
    )
)
@Filter(name = "tenantFilter", condition = "company_id = :companyId")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class CompanyHolidayConfig {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "company_id", nullable = false, unique = true)
    private Company company;

    /** Si true, el sistema saltea feriados al generar turnos. */
    @Column(name = "consider_holidays", nullable = false)
    @Builder.Default
    private Boolean considerHolidays = true;

    /** Código ISO 3166-1 alpha-2 (ej: "AR", "US", "ES"). Default: Argentina. */
    @Column(name = "country_code", length = 3)
    @Builder.Default
    private String countryCode = "AR";

    /**
     * Código de provincia/estado (ej: "BA", "CO" para Córdoba).
     * NULL significa feriados nacionales solamente.
     * En v1.0 no se expone en la UI — se mantiene para uso futuro.
     */
    @Column(name = "region_code", length = 10)
    private String regionCode;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @PrePersist
    protected void onCreate() {
        // AR single-market V1: use AR timezone, VPS runs UTC (R-16 code-comments.md)
        this.createdAt = TimezoneUtils.nowDateTimeFallback();
    }
}
