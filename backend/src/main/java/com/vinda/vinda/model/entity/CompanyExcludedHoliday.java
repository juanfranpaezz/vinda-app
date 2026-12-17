package com.vinda.vinda.model.entity;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.Filter;

import java.time.LocalDate;

/**
 * Feriado específico que la empresa ha excluido del bloqueo automático.
 *
 * Semántica: "aunque el sistema considera este día como feriado, esta empresa
 * quiere trabajar ese día y admite reservas."
 *
 * Ejemplo: Gimnasio que hace "Maratón del Trabajador" el 1° de mayo.
 */
@Entity
@Table(
    name = "company_excluded_holiday",
    uniqueConstraints = @UniqueConstraint(
        name = "uq_excluded_holiday_company_date",
        columnNames = {"company_id", "holiday_date"}
    ),
    indexes = @Index(name = "idx_excluded_holiday_company", columnList = "company_id")
)
@Filter(name = "tenantFilter", condition = "company_id = :companyId")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class CompanyExcludedHoliday {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "company_id", nullable = false)
    private Company company;

    /** Fecha del feriado que se excluye del bloqueo. */
    @Column(name = "holiday_date", nullable = false)
    private LocalDate holidayDate;

    /** Nombre del feriado (informativo, ej: "Día del Trabajador"). */
    @Column(name = "holiday_name", length = 255)
    private String holidayName;
}
