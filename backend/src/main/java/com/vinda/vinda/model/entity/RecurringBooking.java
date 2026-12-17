package com.vinda.vinda.model.entity;

import com.vinda.vinda.model.enums.RecurringBookingFrequency;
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
import org.hibernate.annotations.SQLRestriction;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;

/**
 * Serie de turnos 1:1 recurrentes (V1.0 — GAP #9 análisis 2026-05-16).
 *
 * <p>Modelo: un cliente reserva una vez "8 sesiones semanales con Laura los miércoles 15hs"
 * y el sistema genera N {@link Appointment} individuales con FK a esta serie. Cada
 * appointment puede cancelarse/reagendarse independientemente; cancelar la serie cancela
 * todos los appointments futuros (no los pasados).</p>
 *
 * <p>Multi-tenant: obligatorio filtrar por {@code companyId} (R-04). Soft delete via
 * {@code isActive=false} consistente con resto del sistema (NO usar deleted_at).</p>
 *
 * <p>Diseño conservador V1.0 (CEO directive 2026-05-16): si UN slot intermedio no está
 * disponible al generar, toda la serie hace ROLLBACK. El cliente ve preview ANTES vía
 * endpoint preview y elige saltar o cancelar manualmente — evita el limbo "reservé 5 de 8
 * y no sé qué pasó con los otros 3".</p>
 *
 * @author VINDA Team
 * @since 2026-05-16 (V1.0 Laura — recurring bookings)
 */
@Entity
@Table(name = "recurring_bookings", indexes = {
    // Multi-tenant filter index — R-04 requires companyId filtering en toda query.
    @Index(name = "idx_recurring_booking_company", columnList = "company_id"),
    @Index(name = "idx_recurring_booking_client", columnList = "client_id"),
    @Index(name = "idx_recurring_booking_professional", columnList = "professional_id"),
    @Index(name = "idx_recurring_booking_company_active", columnList = "company_id,is_active"),
})
@Filter(name = "tenantFilter", condition = "company_id = :companyId")
@SQLRestriction("is_active = true")
@Getter
@Setter
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
@ToString(exclude = {"company", "client", "professional", "branch", "service", "appointments"})
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class RecurringBooking {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @EqualsAndHashCode.Include
    private Long id;

    /**
     * Empresa propietaria de la serie (multi-tenant).
     * NOT NULL: una serie SIEMPRE pertenece a una company (no aplicable a profesional
     * independiente fuera de company en V1.0).
     */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "company_id", nullable = false)
    private Company company;

    /**
     * Cliente que reserva la serie. NOT NULL — una serie sin cliente no tiene sentido.
     */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "client_id", nullable = false)
    private ClientProfile client;

    /**
     * Profesional asignado a la serie. NOT NULL en V1.0 — todas las ocurrencias se
     * generan contra el mismo profesional (Laura). Cambiar de profesional mid-serie
     * NO es V1.0; el cliente debe cancelar serie y crear nueva.
     */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "professional_id", nullable = false)
    private ProfessionalProfile professional;

    /**
     * Sucursal donde se prestará el servicio. NOT NULL.
     * Para sesiones virtuales (Laura) se usa branch.isVirtual=true.
     */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "branch_id", nullable = false)
    private Branch branch;

    /**
     * Servicio (define duración). NOT NULL — todas las ocurrencias usan mismo servicio.
     */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "service_id", nullable = false)
    private Service service;

    /**
     * Fecha del PRIMER turno de la serie. Los siguientes se calculan sumando
     * {@link #frequency}.getDaysBetweenOccurrences() iterativamente.
     */
    @Column(name = "first_appointment_date", nullable = false)
    private LocalDate firstAppointmentDate;

    /**
     * Hora de inicio (misma en todas las ocurrencias de la serie en V1.0).
     * NO soporta TZ shift en V1.0 — si el horario base cambia por DST,
     * las ocurrencias futuras siguen el horario original (decisión consciente para no
     * complicar el modelo; Laura puede recrear serie si hay desfasaje).
     */
    @Column(name = "start_time", nullable = false)
    private LocalTime startTime;

    /**
     * Frecuencia de recurrencia. V1.0: WEEKLY o BIWEEKLY (ver enum).
     */
    @Enumerated(EnumType.STRING)
    @Column(name = "frequency", nullable = false, length = 20)
    private RecurringBookingFrequency frequency;

    /**
     * Cantidad de ocurrencias totales (incluyendo la primera).
     * V1.0: 2..12 inclusive — caps duros validados en el service para evitar series
     * gigantes que saturen el calendario del profesional ("paquete 8 sesiones" típico).
     */
    @Column(name = "occurrences", nullable = false)
    private Integer occurrences;

    /**
     * Appointments generados por esta serie. Cascade NONE — cancelar serie NO borra
     * los appointments (cada uno mantiene su historial), solo cambia su status a CANCELLED.
     * El service implementa la lógica de cancelación selectiva (solo futuros).
     */
    @OneToMany(mappedBy = "recurringBooking", fetch = FetchType.LAZY)
    @Builder.Default
    private List<Appointment> appointments = new ArrayList<>();

    /**
     * Soft delete (consistencia con resto del sistema — R-04 / Appointment V14).
     * FALSE = serie cancelada lógicamente. NO confundir con cancelar appointments
     * individuales: una serie con isActive=true puede tener appointments cancelados.
     */
    @Column(name = "is_active", nullable = false)
    @Builder.Default
    private Boolean isActive = true;

    /**
     * Razón de cancelación de la serie completa (NULL si la serie está activa).
     */
    @Column(name = "cancellation_reason", length = 500)
    private String cancellationReason;

    /**
     * Timestamp de cancelación de la serie (NULL si activa).
     */
    @Column(name = "cancelled_at")
    private LocalDateTime cancelledAt;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    /**
     * Helper: marca la serie como cancelada (no toca appointments — lo hace el service).
     */
    public void markCancelled(String reason) {
        this.isActive = false;
        this.cancellationReason = reason;
        this.cancelledAt = LocalDateTime.now();
    }
}
