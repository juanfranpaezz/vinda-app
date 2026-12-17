package com.vinda.vinda.model.entity;

import com.vinda.vinda.model.enums.AssignmentStatus;
import com.vinda.vinda.model.enums.Weekday;
import jakarta.persistence.*;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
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
import java.time.LocalTime;

/**
 * Asignación de profesionales a horarios de sala con workflow de aceptación.
 * 
 * V14 Refactor (2026-01-14):
 * - ELIMINADO deleted_at + @SQLDelete → usa isActive existente
 * - Soft delete ahora via isActive=false
 * 
 * Permite que un profesional trabaje en una sala específica durante ciertos horarios.
 * 
 * WORKFLOW:
 * 1. Owner crea asignación → status = PENDING
 * 2. Se envía notificación al profesional
 * 3. Profesional acepta → status = ACCEPTED (se sincroniza a su calendario)
 *    O rechaza → status = REJECTED (no se sincroniza)
 * 4. Owner puede cancelar → status = CANCELLED (se remueve del calendario)
 * 
 * Casos de uso:
 * 1. Profesional asignado a TODA la sala (weekday, startTime, endTime = null)
 *    → Trabaja en todos los horarios de la sala
 * 
 * 2. Profesional asignado a horarios específicos:
 *    → weekday = 1 (Lunes), startTime = 09:00, endTime = 13:00
 *    → Solo trabaja lunes de 9 a 13 en esa sala
 * 
 * 3. Múltiples profesionales en misma sala:
 *    → Dr. García: Lunes 9-13
 *    → Dra. López: Lunes 13-18
 *    → Sistema asigna turnos al profesional disponible en ese horario
 * 
 * Aplica Single Responsibility Principle + State Pattern (via AssignmentStatus).
 */
@Entity
@Table(name = "professional_room_assignments",
       uniqueConstraints = {
           @UniqueConstraint(columnNames = {"professional_id", "room_id", "weekday", "start_time", "end_time"})
       },
       indexes = {
           @Index(name = "idx_prof_room_assign_prof", columnList = "professional_id"),
           @Index(name = "idx_prof_room_assign_room", columnList = "room_id"),
           @Index(name = "idx_prof_room_assign_weekday", columnList = "weekday"),
           @Index(name = "idx_prof_room_assign_active", columnList = "is_active"),
           @Index(name = "idx_prof_room_assign_room_weekday", columnList = "room_id,weekday")
       })
@Filter(name = "tenantFilter", condition = "room_id IN (SELECT r.id FROM rooms r JOIN branches b ON r.branch_id = b.id WHERE b.company_id = :companyId)")
// B6 F-10 fix (2026-04-25): @SQLRestriction soft-delete filter — see ScheduleSet for rationale.
@SQLRestriction("is_active = true")
@Getter
@Setter
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
@ToString(exclude = {"professional", "room", "assignedBy"})
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ProfessionalRoomAssignment {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @EqualsAndHashCode.Include
    private Long id;

    /**
     * Profesional asignado a la sala.
     * NOT NULL.
     */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "professional_id", nullable = false)
    private ProfessionalProfile professional;

    /**
     * Sala a la que se asigna el profesional.
     * NOT NULL.
     */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "room_id", nullable = false)
    private Room room;

    /**
     * Día de la semana específico (opcional).
     * Si es NULL, aplica a TODOS los días que la sala tenga horarios.
     * Si tiene valor, solo aplica a ese día específico.
     * 
     * MONDAY, TUESDAY, WEDNESDAY, THURSDAY, FRIDAY, SATURDAY, SUNDAY
     */
    @Enumerated(EnumType.STRING)
    @Column(name = "weekday", length = 20)
    private Weekday weekday;

    /**
     * Hora de inicio (opcional).
     * Si es NULL, aplica a TODO el horario de la sala ese día.
     * Si tiene valor, solo aplica desde esta hora.
     */
    @Column(name = "start_time")
    private LocalTime startTime;

    /**
     * Hora de fin (opcional).
     * Si es NULL, aplica hasta el fin del horario de la sala ese día.
     * Si tiene valor, solo aplica hasta esta hora.
     */
    @Column(name = "end_time")
    private LocalTime endTime;

    /**
     * Indica si la asignación está activa.
     * Permite desactivar asignaciones sin eliminarlas.
     */
    @Column(name = "is_active", nullable = false)
    @Builder.Default
    private Boolean isActive = true;

    /**
     * Estado del workflow de asignación.
     * PENDING → ACCEPTED/REJECTED/CANCELLED
     */
    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false)
    @Builder.Default
    private AssignmentStatus status = AssignmentStatus.PENDING;

    /**
     * Usuario (Owner/Supervisor) que creó la asignación.
     */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "assigned_by_user_id")
    private UserAccount assignedBy;

    /**
     * Fecha/hora en que se creó la asignación.
     */
    @CreationTimestamp
    @Column(name = "assigned_at", nullable = false, updatable = false)
    private LocalDateTime assignedAt;

    /**
     * Fecha/hora en que el profesional aceptó.
     */
    @Column(name = "accepted_at")
    private LocalDateTime acceptedAt;

    /**
     * Fecha/hora en que el profesional rechazó.
     */
    @Column(name = "rejected_at")
    private LocalDateTime rejectedAt;

    /**
     * Razón del rechazo (si aplica).
     */
    @Column(name = "rejection_reason", columnDefinition = "TEXT")
    private String rejectionReason;

    /**
     * Flag para indicar si ya se sincronizó al calendario del profesional.
     * TRUE = ya existe entrada en ProfessionalSchedule vinculada.
     */
    @Column(name = "auto_synced_to_schedule", nullable = false)
    @Builder.Default
    private Boolean autoSyncedToSchedule = false;

    @CreationTimestamp
    @Column(nullable = false, updatable = false, name = "created_at")
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(nullable = false, name = "updated_at")
    private LocalDateTime updatedAt;

    /**
     * Validación: Si se especifica startTime, también debe especificarse endTime (y viceversa).
     * Además, endTime debe ser mayor que startTime.
     */
    @PrePersist
    @PreUpdate
    private void validateTimeRange() {
        // Si uno está presente, ambos deben estar presentes
        if ((startTime != null && endTime == null) || (startTime == null && endTime != null)) {
            throw new IllegalArgumentException("Both startTime and endTime must be specified together, or both must be null");
        }
        
        // Si ambos están presentes, endTime debe ser mayor que startTime
        if (startTime != null && endTime != null && !endTime.isAfter(startTime)) {
            throw new IllegalArgumentException("endTime must be greater than startTime");
        }
    }

    /**
     * Helpers para workflow de estados.
     */
    public boolean isPending() {
        return status == AssignmentStatus.PENDING;
    }

    public boolean isAccepted() {
        return status == AssignmentStatus.ACCEPTED;
    }

    public boolean isRejected() {
        return status == AssignmentStatus.REJECTED;
    }

    public boolean isCancelled() {
        return status == AssignmentStatus.CANCELLED;
    }

    public boolean canTransitionTo(AssignmentStatus targetStatus) {
        return status.canTransitionTo(targetStatus);
    }
}

