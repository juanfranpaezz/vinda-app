package com.vinda.vinda.model.entity;

import com.vinda.vinda.model.enums.AbsenceStatus;
import com.vinda.vinda.model.enums.AbsenceType;
import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.ToString;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.Filter;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * Ausencia planificada de un profesional dentro de una empresa.
 *
 * Flujo solicitud (profesional pide):
 *   REQUESTED → owner aprueba → APPROVED → consecuencias (cancelar slots, notificar clientes)
 *   REQUESTED → owner rechaza → REJECTED
 *
 * Flujo directo (owner/supervisor registra):
 *   APPROVED inmediato → consecuencias
 *
 * La ausencia puede ser de día completo (FULL_DAY) o parcial (TIME_RANGE).
 * Para TIME_RANGE se usan {@link AbsenceDayPattern} que definen qué días y horas se cubren.
 *
 * Cuando está APPROVED, el sistema:
 * 1. Cancela slots AVAILABLE sin clientes en el rango afectado.
 * 2. Notifica a clientes con turnos activos (plazo configurable por empresa).
 * 3. Un cron cancela turnos sin respuesta al vencer el plazo.
 * 4. AppointmentGenerationServiceImpl no genera slots en fechas/horas cubiertas.
 *
 * @since Sprint 3 #23, rediseñado Sprint 4
 */
@Entity
@Table(name = "professional_absences",
        indexes = {
                @Index(name = "idx_absence_professional", columnList = "professional_id"),
                @Index(name = "idx_absence_company", columnList = "company_id"),
                @Index(name = "idx_absence_dates", columnList = "start_date,end_date"),
                @Index(name = "idx_absence_status", columnList = "professional_id,status,start_date,end_date")
        })
@Filter(name = "tenantFilter", condition = "company_id = :companyId")
@Getter
@Setter
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
@ToString(exclude = {"professional", "company", "createdBy", "resolvedBy"})
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ProfessionalAbsence {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @EqualsAndHashCode.Include
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "professional_id", nullable = false)
    private ProfessionalProfile professional;

    /** Nullable transitoriamente para compatibilidad con legacy createAbsence. Fase 5 lo hace obligatorio. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "company_id")
    private Company company;

    // ── Rango de fechas ───────────────────────────────────────────────────────

    @Column(name = "start_date", nullable = false)
    private LocalDate startDate;

    @Column(name = "end_date", nullable = false)
    private LocalDate endDate;

    // ── Tipo y estado ─────────────────────────────────────────────────────────

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    @Builder.Default
    private AbsenceType absenceType = AbsenceType.FULL_DAY;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    @Builder.Default
    private AbsenceStatus status = AbsenceStatus.REQUESTED;

    // ── Motivo ────────────────────────────────────────────────────────────────

    /** Motivo visible para owner/supervisor (no se expone al cliente). */
    @Column(length = 500)
    private String reason;

    /** Motivo del rechazo (si status = REJECTED). */
    @Column(name = "rejection_reason", length = 500)
    private String rejectionReason;

    // ── Quién creó y quién resolvió ───────────────────────────────────────────

    /** Usuario que creó la ausencia (profesional que la solicitó, u owner que la registró). */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "created_by_id")
    private UserAccount createdBy;

    /** Owner/supervisor que aprobó o rechazó (null si fue registro directo del owner). */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "resolved_by_id")
    private UserAccount resolvedBy;

    @Column(name = "resolved_at")
    private LocalDateTime resolvedAt;

    // ── Notificaciones ────────────────────────────────────────────────────────

    @Column(name = "notified_at")
    private LocalDateTime notifiedAt;

    @Column(name = "affected_appointments_count")
    @Builder.Default
    private Integer affectedAppointmentsCount = 0;

    /**
     * Redundante con status == CANCELLED; persistido porque la tabla lo exige (NOT NULL sin default).
     * Mantener sincronizado con status en @PrePersist / @PreUpdate.
     */
    @Column(name = "cancelled", nullable = false)
    @Builder.Default
    private Boolean cancelled = false;

    // ── Patrones de días (para TIME_RANGE) ────────────────────────────────────

    @OneToMany(mappedBy = "absence", cascade = CascadeType.ALL, orphanRemoval = true)
    @Builder.Default
    private List<AbsenceDayPattern> dayPatterns = new ArrayList<>();

    // ── Timestamps ────────────────────────────────────────────────────────────

    @CreationTimestamp
    @Column(nullable = false, updatable = false, name = "created_at")
    private LocalDateTime createdAt;

    // ── Helpers ───────────────────────────────────────────────────────────────

    @PrePersist
    @PreUpdate
    private void syncCancelled() {
        this.cancelled = this.status == AbsenceStatus.CANCELLED;
    }

    /**
     * True si la ausencia está aprobada y el rango de fechas incluye hoy.
     */
    public boolean isCurrentlyActive() {
        if (status != AbsenceStatus.APPROVED) return false;
        LocalDate today = LocalDate.now();
        return !today.isBefore(startDate) && !today.isAfter(endDate);
    }

    /**
     * True si la ausencia está aprobada y la fecha de fin ya pasó.
     */
    public boolean isFinished() {
        return status == AbsenceStatus.APPROVED && endDate.isBefore(LocalDate.now());
    }
}
