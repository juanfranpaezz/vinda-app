package com.vinda.vinda.model.entity;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.Setter;
import lombok.ToString;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.Filter;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * Suplencia: un profesional sustituye a otro durante un rango de fechas.
 *
 * Se usa cuando el profesional titular tiene una ausencia aprobada.
 * El suplente debe tener asignado el mismo servicio.
 * Los turnos del titular se reasignan al suplente sin cancelarlos.
 */
@Entity
@Table(name = "professional_substitutions",
       indexes = {
           @Index(name = "idx_ps_company", columnList = "company_id"),
           @Index(name = "idx_ps_original", columnList = "original_professional_id"),
           @Index(name = "idx_ps_substitute", columnList = "substitute_professional_id"),
           @Index(name = "idx_ps_dates", columnList = "start_date,end_date"),
           @Index(name = "idx_ps_active", columnList = "is_active")
       })
@Filter(name = "tenantFilter", condition = "company_id = :companyId")
@Getter
@Setter
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
@ToString(exclude = {"company", "originalProfessional", "substituteProfessional"})
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ProfessionalSubstitution {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @EqualsAndHashCode.Include
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "company_id", nullable = false)
    private Company company;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "original_professional_id", nullable = false)
    private ProfessionalProfile originalProfessional;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "substitute_professional_id", nullable = false)
    private ProfessionalProfile substituteProfessional;

    @Column(name = "start_date", nullable = false)
    private LocalDate startDate;

    @Column(name = "end_date", nullable = false)
    private LocalDate endDate;

    @Column(length = 500)
    private String reason;

    @Column(name = "is_active", nullable = false)
    @Builder.Default
    private Boolean isActive = true;

    @CreationTimestamp
    @Column(nullable = false, updatable = false, name = "created_at")
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(nullable = false, name = "updated_at")
    private LocalDateTime updatedAt;

    @PrePersist
    @PreUpdate
    private void validate() {
        if (startDate != null && endDate != null && endDate.isBefore(startDate)) {
            throw new IllegalArgumentException("endDate must be >= startDate");
        }
        if (originalProfessional != null && substituteProfessional != null
                && originalProfessional.equals(substituteProfessional)) {
            throw new IllegalArgumentException("substitute cannot be the same as original");
        }
    }

    public boolean coversDate(LocalDate date) {
        return date != null
                && !date.isBefore(startDate)
                && !date.isAfter(endDate);
    }
}
