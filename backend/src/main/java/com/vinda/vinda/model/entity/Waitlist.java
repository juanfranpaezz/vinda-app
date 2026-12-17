package com.vinda.vinda.model.entity;

import com.vinda.vinda.utils.TimezoneUtils;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.Filter;

import java.time.LocalDateTime;

/**
 * Lista de espera para servicios sin disponibilidad.
 * El cliente es notificado en orden FIFO cuando se libera un cupo.
 *
 * Dos tipos:
 *  - NEW_SLOT      : espera que el owner cree nuevos turnos.
 *  - CANCELLATION  : ya tiene turno pero quiere adelantarlo si alguien cancela.
 *
 * Flujo de oferta:
 *  1. Se detecta un cupo libre → se llama a notifyFirstInLine().
 *  2. Se setean offeredAppointmentId y notifiedAt en la entrada.
 *  3. Si el cliente acepta antes del timeout (24 h) → isActive = false (completado).
 *  4. Si rechaza o expira el timeout → isActive = false, se notifica al siguiente.
 */
@Entity
@Table(
    name = "waitlist",
    indexes = {
        @Index(name = "idx_waitlist_service_active",   columnList = "service_id,is_active"),
        @Index(name = "idx_waitlist_professional",     columnList = "professional_id,is_active"),
        @Index(name = "idx_waitlist_user_active",      columnList = "user_id,is_active"),
        @Index(name = "idx_waitlist_notified",         columnList = "notified_at")
    }
)
@Filter(name = "tenantFilter", condition = "company_id = :companyId")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class Waitlist {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", nullable = false)
    private UserAccount user;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "company_id", nullable = false)
    private Company company;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "service_id", nullable = false)
    private Service service;

    /** NULL = cualquier profesional del servicio */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "professional_id")
    private ProfessionalProfile professional;

    @Enumerated(EnumType.STRING)
    @Column(name = "waitlist_type", nullable = false, length = 20)
    private WaitlistType waitlistType;

    /** Solo para CANCELLATION: turno actual que el cliente quiere adelantar */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "current_appointment_id")
    private Appointment currentAppointment;

    /** Solo para CANCELLATION: quiere un turno antes de esta fecha */
    @Column(name = "desired_date_before")
    private LocalDateTime desiredDateBefore;

    @Column(name = "is_active", nullable = false)
    @Builder.Default
    private Boolean isActive = true;

    /** ID del turno que se le está ofreciendo actualmente (durante timeout de 24 h) */
    @Column(name = "offered_appointment_id")
    private Long offeredAppointmentId;

    /** Cuándo se le envió la notificación de cupo disponible (inicio del countdown de 24 h) */
    @Column(name = "notified_at")
    private LocalDateTime notifiedAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @PrePersist
    protected void onCreate() {
        // AR single-market V1: use AR timezone, VPS runs UTC (R-16 code-comments.md)
        this.createdAt = TimezoneUtils.nowDateTimeFallback();
    }

    public enum WaitlistType {
        NEW_SLOT,     // Espera nuevos turnos
        CANCELLATION  // Espera cancelación para adelantar su turno
    }
}
