package com.vinda.vinda.model.entity;

import com.vinda.vinda.model.enums.AssignmentChangeType;
import com.vinda.vinda.model.enums.AssignmentChangeStatus;
import com.vinda.vinda.utils.TimezoneUtils;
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
import org.hibernate.annotations.UpdateTimestamp;

import java.time.LocalDateTime;
import java.time.LocalTime;

/**
 * Solicitud de cambio de asignación de sala por parte de un profesional.
 * 
 * WORKFLOW:
 * 1. Profesional tiene una asignación ACCEPTED en una sala
 * 2. Necesita modificar/cancelar → crea RoomAssignmentChangeRequest
 * 3. Se notifica al Owner/Supervisor
 * 4. Owner revisa y aprueba/rechaza
 * 5. Si se aprueba:
 *    - CANCEL: Se cancela ProfessionalRoomAssignment (status = CANCELLED)
 *    - MODIFY_TIME: Se actualiza ProfessionalRoomAssignment con nuevos horarios
 *    - REMOVE_DAY: Se elimina ese día de la asignación
 */
@Entity
@Table(name = "room_assignment_change_requests",
       indexes = {
           @Index(name = "idx_rachange_request_assignment", columnList = "assignment_id"),
           @Index(name = "idx_rachange_request_professional", columnList = "requested_by_professional_id"),
           @Index(name = "idx_rachange_request_status", columnList = "status"),
           @Index(name = "idx_rachange_request_type", columnList = "change_type"),
           @Index(name = "idx_rachange_request_reviewed_by", columnList = "reviewed_by_user_id")
       })
@Filter(name = "tenantFilter", condition = "assignment_id IN (SELECT pra.id FROM professional_room_assignments pra JOIN rooms r ON pra.room_id = r.id JOIN branches b ON r.branch_id = b.id WHERE b.company_id = :companyId)")
@Getter
@Setter
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
@ToString(exclude = {"assignment", "requestedBy", "reviewedBy"})
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class RoomAssignmentChangeRequest {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @EqualsAndHashCode.Include
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "assignment_id", nullable = false)
    private ProfessionalRoomAssignment assignment;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "requested_by_professional_id", nullable = false)
    private ProfessionalProfile requestedBy;

    /**
     * Tipo de cambio solicitado.
     * Optimizado: VARCHAR(20) suficiente para valores ENUM (~15 chars).
     * Antes: VARCHAR(50) - desperdiciaba 30 bytes/registro.
     */
    @Enumerated(EnumType.STRING)
    @Column(name = "change_type", nullable = false, length = 20)
    private AssignmentChangeType changeType;

    /**
     * Estado de la solicitud.
     * Optimizado: VARCHAR(20) para valores ENUM.
     */
    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    @Builder.Default
    private AssignmentChangeStatus status = AssignmentChangeStatus.PENDING;

    /**
     * Razón de la solicitud de cambio.
     * Optimizado: VARCHAR(500) - típicamente son mensajes cortos.
     * Antes: TEXT (65KB máx) era innecesario.
     */
    @Column(name = "request_reason", nullable = false, length = 500)
    private String requestReason;

    @Enumerated(EnumType.STRING)
    @Column(name = "proposed_weekday")
    private com.vinda.vinda.model.enums.Weekday proposedWeekday;

    @Column(name = "proposed_start_time")
    private LocalTime proposedStartTime;

    @Column(name = "proposed_end_time")
    private LocalTime proposedEndTime;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "reviewed_by_user_id")
    private UserAccount reviewedBy;

    @Column(name = "reviewed_at")
    private LocalDateTime reviewedAt;

    /**
     * Razón de la respuesta (aprobación/rechazo).
     * OPTIMIZACIÓN NIVEL 1: TEXT → VARCHAR(500)
     */
    @Column(name = "response_reason", length = 500)
    private String responseReason;

    @CreationTimestamp
    @Column(nullable = false, updatable = false, name = "created_at")
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(nullable = false, name = "updated_at")
    private LocalDateTime updatedAt;

    @PrePersist
    @PreUpdate
    private void validate() {
        if (changeType == AssignmentChangeType.MODIFY_TIME) {
            if (proposedStartTime == null || proposedEndTime == null) {
                throw new IllegalArgumentException(
                    "MODIFY_TIME change request requires proposedStartTime and proposedEndTime"
                );
            }
            if (!proposedEndTime.isAfter(proposedStartTime)) {
                throw new IllegalArgumentException(
                    "proposedEndTime must be after proposedStartTime"
                );
            }
        }
        
        if (changeType == AssignmentChangeType.REMOVE_DAY && proposedWeekday == null) {
            throw new IllegalArgumentException(
                "REMOVE_DAY change request requires proposedWeekday"
            );
        }
    }

    public boolean isPending() {
        return status == AssignmentChangeStatus.PENDING;
    }

    public boolean isApproved() {
        return status == AssignmentChangeStatus.APPROVED;
    }

    public boolean isRejected() {
        return status == AssignmentChangeStatus.REJECTED;
    }

    public void approve(UserAccount reviewer, String reason) {
        if (!isPending()) {
            throw new IllegalStateException("Can only approve PENDING requests");
        }
        this.status = AssignmentChangeStatus.APPROVED;
        this.reviewedBy = reviewer;
        // AR single-market V1: use AR timezone, VPS runs UTC (R-16 code-comments.md)
        this.reviewedAt = TimezoneUtils.nowDateTimeFallback();
        this.responseReason = reason;
    }

    public void reject(UserAccount reviewer, String reason) {
        if (!isPending()) {
            throw new IllegalStateException("Can only reject PENDING requests");
        }
        this.status = AssignmentChangeStatus.REJECTED;
        this.reviewedBy = reviewer;
        // AR single-market V1: use AR timezone, VPS runs UTC (R-16 code-comments.md)
        this.reviewedAt = TimezoneUtils.nowDateTimeFallback();
        this.responseReason = reason;
    }
}

