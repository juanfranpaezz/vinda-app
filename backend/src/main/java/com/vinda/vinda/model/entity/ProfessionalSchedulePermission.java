package com.vinda.vinda.model.entity;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.LocalDateTime;

/**
 * Permisos de gestión de horarios del profesional en una empresa.
 * 
 * Define si el owner/supervisor de una empresa puede modificar los horarios
 * del profesional directamente o si requiere aprobación.
 * 
 * Relaciones:
 * - ProfessionalCompanyAssignment: ONE-TO-ONE (un assignment tiene un permiso)
 * 
 * Lógica:
 * - allowsFullManagement = true: Owner puede modificar horarios sin aprobación
 * - allowsFullManagement = false: Cada cambio requiere crear ScheduleChangeRequest
 * 
 * Se crea automáticamente cuando el profesional acepta una invitación,
 * basándose en el campo `allows_schedule_management` de ProfessionalInvitation.
 */
@Entity
@Table(name = "professional_schedule_permissions",
       uniqueConstraints = {
           @UniqueConstraint(name = "uk_schedule_perm_assignment", 
                           columnNames = "professional_company_assignment_id")
       },
       indexes = {
           @Index(name = "idx_schedule_perm_assignment", 
                  columnList = "professional_company_assignment_id")
       })
@Getter
@Setter
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
@ToString(exclude = {"assignment"})
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ProfessionalSchedulePermission {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @EqualsAndHashCode.Include
    private Long id;

    /**
     * Asignación profesional-empresa a la que aplica este permiso.
     * Relación ONE-TO-ONE.
     */
    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "professional_company_assignment_id", nullable = false)
    private ProfessionalCompanyAssignment assignment;

    /**
     * Si true: Owner puede modificar horarios directamente sin aprobación.
     * Si false: Cada modificación crea una ScheduleChangeRequest que el profesional debe aprobar.
     */
    @Column(name = "allows_full_management", nullable = false)
    @Builder.Default
    private Boolean allowsFullManagement = false;

    @CreationTimestamp
    @Column(nullable = false, updatable = false, name = "created_at")
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(nullable = false, name = "updated_at")
    private LocalDateTime updatedAt;
}

