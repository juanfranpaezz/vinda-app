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

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * Lista de espera específica para clases fijas.
 *
 * A diferencia de la waitlist normal (Waitlist entity), esta requiere que
 * TODAS las sesiones del mes tengan lugar libre para poder ofrecer la inscripción.
 */
@Entity
@Table(name = "fixed_class_waitlist",
       indexes = {
           @Index(name = "idx_fcw_user", columnList = "user_id"),
           @Index(name = "idx_fcw_company", columnList = "company_id"),
           @Index(name = "idx_fcw_schedule_set", columnList = "schedule_set_id"),
           @Index(name = "idx_fcw_active", columnList = "is_active")
       })
@Filter(name = "tenantFilter", condition = "company_id = :companyId")
@Getter
@Setter
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
@ToString(exclude = {"user", "company", "scheduleSet"})
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class FixedClassWaitlist {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @EqualsAndHashCode.Include
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", nullable = false)
    private UserAccount user;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "company_id", nullable = false)
    private Company company;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "schedule_set_id", nullable = false)
    private ScheduleSet scheduleSet;

    @Column(name = "desired_period_start")
    private LocalDate desiredPeriodStart;

    @Column(name = "is_active", nullable = false)
    @Builder.Default
    private Boolean isActive = true;

    @Column(name = "notified_at")
    private LocalDateTime notifiedAt;

    @CreationTimestamp
    @Column(nullable = false, updatable = false, name = "created_at")
    private LocalDateTime createdAt;
}
