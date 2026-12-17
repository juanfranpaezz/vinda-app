package com.vinda.vinda.model.entity;

import com.vinda.vinda.model.enums.EnrollmentStatus;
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

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * Inscripción de un cliente a una clase fija (mensual).
 *
 * Al inscribirse, el sistema reserva automáticamente todos los turnos
 * del ScheduleSet para el periodo (periodStart → periodEnd).
 *
 * Reglas:
 * - El periodo es exactamente 1 mes (del día X al día X-1 del mes siguiente)
 * - El inscripto NO puede cancelar sesiones individuales
 * - Si no paga dentro del plazo de gracia, la inscripción se cancela
 * - Auto-renovación opcional
 * - No puede inscribirse dos veces a la misma clase en el mismo periodo
 */
@Entity
@Table(name = "fixed_class_enrollments",
       indexes = {
           @Index(name = "idx_fce_client", columnList = "client_id"),
           @Index(name = "idx_fce_company", columnList = "company_id"),
           @Index(name = "idx_fce_schedule_set", columnList = "schedule_set_id"),
           @Index(name = "idx_fce_status", columnList = "status"),
           @Index(name = "idx_fce_period", columnList = "period_start,period_end")
       })
@Filter(name = "tenantFilter", condition = "company_id = :companyId")
@Getter
@Setter
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
@ToString(exclude = {"client", "company", "scheduleSet"})
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class FixedClassEnrollment {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @EqualsAndHashCode.Include
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "client_id", nullable = false)
    private UserAccount client;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "company_id", nullable = false)
    private Company company;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "schedule_set_id", nullable = false)
    private ScheduleSet scheduleSet;

    @Column(name = "period_start", nullable = false)
    private LocalDate periodStart;

    @Column(name = "period_end", nullable = false)
    private LocalDate periodEnd;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    @Builder.Default
    private EnrollmentStatus status = EnrollmentStatus.PENDING_PAYMENT;

    @Column(name = "is_paid", nullable = false)
    @Builder.Default
    private Boolean isPaid = false;

    @Column(name = "auto_renew", nullable = false)
    @Builder.Default
    private Boolean autoRenew = false;

    @Column(name = "paid_amount", precision = 10, scale = 2)
    private BigDecimal paidAmount;

    @Column(length = 3)
    @Builder.Default
    private String currency = "ARS";

    @CreationTimestamp
    @Column(nullable = false, updatable = false, name = "created_at")
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(nullable = false, name = "updated_at")
    private LocalDateTime updatedAt;

    public boolean isActiveEnrollment() {
        return status == EnrollmentStatus.ACTIVE && !isExpiredPeriod();
    }

    public boolean isExpiredPeriod() {
        return periodEnd != null && LocalDate.now().isAfter(periodEnd);
    }

    /**
     * Calcula el periodo de renovación (mes siguiente).
     *
     * Null guard: periodEnd has nullable=false in the DB schema, but legacy rows created
     * before this field existed may arrive with null. Throwing IllegalStateException here
     * is intentional: renewEnrollment() wraps each row in a try/catch and logs the failure,
     * so a single corrupt row does not abort the entire renewal batch.
     */
    public LocalDate getNextPeriodStart() {
        if (periodEnd == null) {
            throw new IllegalStateException(
                "Cannot compute next period: enrollment id=" + id + " has null periodEnd (data integrity issue)");
        }
        return periodEnd.plusDays(1);
    }

    public LocalDate getNextPeriodEnd() {
        return getNextPeriodStart().plusMonths(1).minusDays(1);
    }
}
