package com.vinda.vinda.model.entity;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.Filter;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * Día no laborable personalizado definido por la empresa.
 *
 * Semántica opuesta a CompanyExcludedHoliday:
 * - CompanyExcludedHoliday  → feriado público en el que la empresa DECIDE trabajar
 * - CompanyCustomBlockedDate → día normal en el que la empresa DECIDE no trabajar
 *
 * Ejemplos: cumpleaños del dueño, cierre por mudanza, vacaciones de verano fuera
 * de los feriados oficiales, etc.
 *
 * HolidayService.isHolidayForCompany() retorna true para estos días cuando
 * considerHolidays está activo, bloqueando la generación de turnos.
 *
 * @since 2026-02-22
 */
@Entity
@Table(
    name = "company_custom_blocked_dates",
    uniqueConstraints = @UniqueConstraint(
        name = "uq_custom_blocked_company_date",
        columnNames = {"company_id", "blocked_date"}
    ),
    indexes = @Index(name = "idx_custom_blocked_company", columnList = "company_id")
)
@Filter(name = "tenantFilter", condition = "company_id = :companyId")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class CompanyCustomBlockedDate {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "company_id", nullable = false)
    private Company company;

    /** Fecha bloqueada. */
    @Column(name = "blocked_date", nullable = false)
    private LocalDate blockedDate;

    /** Motivo o nombre descriptivo (ej: "Cumpleaños del dueño", "Cierre por refacción"). */
    @Column(name = "reason", length = 255)
    private String reason;

    /**
     * Si es true, el bloqueo se repite cada año en el mismo mes y día (ignorando el año de blockedDate).
     * Útil para cumpleaños, aniversarios, cierres anuales, etc.
     * Si es false, solo aplica para el año exacto de blockedDate.
     */
    @Column(name = "repeat_yearly", nullable = false)
    @Builder.Default
    private Boolean repeatYearly = false;

    @CreationTimestamp
    @Column(nullable = false, updatable = false, name = "created_at")
    private LocalDateTime createdAt;
}
