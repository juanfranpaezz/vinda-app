package com.vinda.vinda.model.entity;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.Filter;
import org.hibernate.annotations.UpdateTimestamp;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * Plan de membresía definido por la empresa.
 *
 * Ejemplos: "Mensual", "Trimestral", "Anual".
 * El owner crea planes; los clientes son suscriptos por el owner.
 */
@Entity
@Table(name = "membership_plans",
       indexes = {
           @Index(name = "idx_membership_plan_company", columnList = "company_id"),
           @Index(name = "idx_membership_plan_active", columnList = "active")
       })
@Filter(name = "tenantFilter", condition = "company_id = :companyId")
@Getter @Setter
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
@ToString(exclude = {"company"})
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class MembershipPlan {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @EqualsAndHashCode.Include
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "company_id", nullable = false)
    private Company company;

    @Column(nullable = false, length = 100)
    private String name;

    @Column(length = 500)
    private String description;

    /** Duración en días (ej: 30 para mensual, 90 para trimestral). */
    @Column(name = "duration_days", nullable = false)
    private Integer durationDays;

    @Column(precision = 10, scale = 2)
    private BigDecimal price;

    @Column(nullable = false)
    @Builder.Default
    private Boolean active = true;

    @CreationTimestamp
    @Column(nullable = false, updatable = false, name = "created_at")
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at")
    private LocalDateTime updatedAt;
}
