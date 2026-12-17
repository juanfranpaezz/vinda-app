package com.vinda.vinda.model.entity;

import com.vinda.vinda.model.enums.UserRole;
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
import org.hibernate.annotations.SQLRestriction;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.LocalDateTime;

@Entity
@Table(name = "professional_company_assignments",
       uniqueConstraints = {
           @UniqueConstraint(columnNames = {"professional_id", "company_id", "branch_id"})
       },
       indexes = {
           @Index(name = "idx_pca_company_active", columnList = "company_id,is_active"),
           @Index(name = "idx_pca_professional_active", columnList = "professional_id,is_active"),
           @Index(name = "idx_pca_company_active_sched", columnList = "company_id,is_active,schedule_only")
       })
@Filter(name = "tenantFilter", condition = "company_id = :companyId")
// B6 F-10 fix (2026-04-25): @SQLRestriction soft-delete filter
@SQLRestriction("is_active = true")
@Getter
@Setter
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
@ToString(exclude = {"professional", "company", "branch"})
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ProfessionalCompanyAssignment {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @EqualsAndHashCode.Include
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "professional_id", nullable = false)
    private ProfessionalProfile professional;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "company_id", nullable = false)
    private Company company;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "branch_id")
    private Branch branch;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private UserRole role;

    @Column(name = "is_active", nullable = false)
    @Builder.Default
    private Boolean isActive = true;

    @Column(name = "schedule_only", nullable = false)
    @Builder.Default
    private Boolean scheduleOnly = false;

    // ==================== SLOTS DINÁMICOS ====================

    @Column(name = "is_dynamic_slots", nullable = false)
    @Builder.Default
    private Boolean isDynamicSlots = false;

    @Column(name = "buffer_minutes_between_appointments", nullable = false)
    @Builder.Default
    private Integer bufferMinutesBetweenAppointments = 0;

    @Column(name = "dynamic_slots_activated_at")
    private LocalDateTime dynamicSlotsActivatedAt;

    // ==================== DATOS DE EMPLEO ====================

    @Column(name = "hired_at")
    private LocalDateTime hiredAt;

    @Column(name = "left_at")
    private LocalDateTime leftAt;

    // ==================== MARKETPLACE SPLIT (LF-6 2026-04-28) ====================

    /**
     * Si TRUE, este profesional en esta empresa es el destinatario de pago residual.
     * Solo puede haber UN profesional con isDefaultPayoutDestination=true por empresa.
     * Nota: vive en Assignment (no ProfessionalProfile) porque un profesional puede
     * trabajar en múltiples empresas con diferente config de pagos.
     * (Anti-patrón: NO hardcodear quién es el default — feedback_no_hardcode_configurable.md)
     */
    @Column(name = "is_default_payout_destination", nullable = false)
    @Builder.Default
    private Boolean isDefaultPayoutDestination = Boolean.FALSE;

    @CreationTimestamp
    @Column(nullable = false, updatable = false, name = "created_at")
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(nullable = false, name = "updated_at")
    private LocalDateTime updatedAt;
}
