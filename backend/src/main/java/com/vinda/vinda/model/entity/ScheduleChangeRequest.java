package com.vinda.vinda.model.entity;

import com.vinda.vinda.model.enums.ScheduleChangeStatus;
import com.vinda.vinda.model.enums.ScheduleChangeType;
import com.vinda.vinda.utils.TimezoneUtils;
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

import java.time.LocalDateTime;

/**
 * Solicitud de cambio de horario iniciada por OWNER hacia PROFESIONAL.
 * 
 * WORKFLOW (Owner → Professional):
 * 1. Owner propone cambios al horario del profesional
 * 2. Se crea ScheduleChangeRequest con status=PENDING
 * 3. Se notifica al profesional
 * 4. Profesional aprueba/rechaza la solicitud
 * 5. Si aprueba: cambios se aplican automáticamente
 * 6. Si rechaza o expira: cambios no se aplican
 * 
 * IMPORTANTE: NO confundir con RoomAssignmentChangeRequest que es el flujo inverso
 * (Professional → Owner para cambios en asignaciones de sala).
 */
@Entity
@Table(name = "schedule_change_requests",
       indexes = {
           @Index(name = "idx_schedule_change_professional", columnList = "professional_id"),
           @Index(name = "idx_schedule_change_company", columnList = "company_id"),
           @Index(name = "idx_schedule_change_requester", columnList = "requester_id"),
           @Index(name = "idx_schedule_change_status", columnList = "status"),
           @Index(name = "idx_schedule_change_type", columnList = "change_type"),
           @Index(name = "idx_schedule_change_expires", columnList = "expires_at")
       })
@Filter(name = "tenantFilter", condition = "company_id = :companyId")
@Getter
@Setter
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
@ToString(exclude = {"professional", "company", "requestedBy"})
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ScheduleChangeRequest {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @EqualsAndHashCode.Include
    private Long id;

    /**
     * Profesional cuyo horario será modificado.
     */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "professional_id", nullable = false)
    private ProfessionalProfile professional;

    /**
     * Empresa en la que se aplica el cambio.
     */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "company_id", nullable = false)
    private Company company;

    /**
     * Usuario (Owner/Supervisor) que solicita el cambio.
     */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "requester_id", nullable = false)
    private UserAccount requestedBy;

    /**
     * Tipo de cambio (FULL_UPDATE, ADD_SLOTS, REMOVE_SLOTS).
     * Optimizado: VARCHAR(20) suficiente para valores ENUM.
     */
    @Enumerated(EnumType.STRING)
    @Column(name = "change_type", nullable = false, length = 20)
    private ScheduleChangeType changeType;

    /**
     * Estado (PENDING, APPROVED, REJECTED, EXPIRED).
     * Optimizado: VARCHAR(20) suficiente para valores ENUM.
     */
    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    @Builder.Default
    private ScheduleChangeStatus status = ScheduleChangeStatus.PENDING;

    /**
     * Datos del cambio propuesto (JSON con ScheduleBlockDTO[]).
     * MANTENER TEXT: Este campo contiene JSON que puede ser grande.
     */
    @Column(name = "change_data", nullable = false, columnDefinition = "TEXT")
    private String changeData;

    /**
     * Mensaje del requester explicando el cambio.
     * OPTIMIZACIÓN NIVEL 1: TEXT → VARCHAR(500)
     */
    @Column(name = "requester_message", length = 500)
    private String requesterMessage;

    /**
     * Respuesta del profesional.
     * OPTIMIZACIÓN NIVEL 1: TEXT → VARCHAR(500)
     */
    @Column(name = "response_message", length = 500)
    private String responseMessage;

    /**
     * Fecha/hora de respuesta.
     */
    @Column(name = "responded_at")
    private LocalDateTime respondedAt;

    /**
     * Fecha/hora de expiración.
     */
    @Column(name = "expires_at")
    private LocalDateTime expiresAt;

    @CreationTimestamp
    @Column(nullable = false, updatable = false, name = "created_at")
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(nullable = false, name = "updated_at")
    private LocalDateTime updatedAt;

    // ===================================================================
    // Helper Methods
    // ===================================================================

    public boolean isPending() {
        return status == ScheduleChangeStatus.PENDING;
    }

    public boolean isApproved() {
        return status == ScheduleChangeStatus.APPROVED;
    }

    public boolean isRejected() {
        return status == ScheduleChangeStatus.REJECTED;
    }

    public boolean isExpired() {
        return status == ScheduleChangeStatus.EXPIRED ||
               // AR single-market V1: use AR timezone, VPS runs UTC (R-16 code-comments.md)
               (expiresAt != null && TimezoneUtils.nowDateTimeFallback().isAfter(expiresAt));
    }

    public boolean canBeResponded() {
        return isPending() && !isExpired();
    }

    /**
     * Marca la solicitud como aprobada.
     */
    public void approve(String responseMsg) {
        if (!canBeResponded()) {
            throw new IllegalStateException("Cannot approve: request is not pending or has expired");
        }
        this.status = ScheduleChangeStatus.APPROVED;
        this.responseMessage = responseMsg;
        // AR single-market V1: use AR timezone, VPS runs UTC (R-16 code-comments.md)
        this.respondedAt = TimezoneUtils.nowDateTimeFallback();
    }

    /**
     * Marca la solicitud como rechazada.
     */
    public void reject(String responseMsg) {
        if (!canBeResponded()) {
            throw new IllegalStateException("Cannot reject: request is not pending or has expired");
        }
        this.status = ScheduleChangeStatus.REJECTED;
        this.responseMessage = responseMsg;
        // AR single-market V1: use AR timezone, VPS runs UTC (R-16 code-comments.md)
        this.respondedAt = TimezoneUtils.nowDateTimeFallback();
    }

    /**
     * Marca la solicitud como expirada.
     */
    public void expire() {
        if (!isPending()) {
            throw new IllegalStateException("Cannot expire: request is not pending");
        }
        this.status = ScheduleChangeStatus.EXPIRED;
        // AR single-market V1: use AR timezone, VPS runs UTC (R-16 code-comments.md)
        this.respondedAt = TimezoneUtils.nowDateTimeFallback();
    }
}

