package com.vinda.vinda.model.entity;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.Filter;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.LocalDateTime;

/**
 * Programa de fidelidad tipo "tarjeta de sellos" configurado por el owner.
 *
 * V1: una empresa tiene máximo un programa activo.
 * Ejemplo: "Comprá 10, el 11 es gratis".
 */
@Entity
@Table(name = "loyalty_programs",
       indexes = {
           @Index(name = "idx_loyalty_program_company", columnList = "company_id"),
           @Index(name = "idx_loyalty_program_active", columnList = "active")
       })
@Filter(name = "tenantFilter", condition = "company_id = :companyId")
@Getter
@Setter
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
@ToString(exclude = {"company"})
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class LoyaltyProgram {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @EqualsAndHashCode.Include
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "company_id", nullable = false)
    private Company company;

    /** Cantidad de sellos necesarios para completar la tarjeta y obtener la recompensa. */
    @Column(name = "required_stamps", nullable = false)
    private Integer requiredStamps;

    /** Descripción del premio (ej: "Un servicio gratis a elección"). */
    @Column(name = "reward_description", nullable = false, length = 300)
    private String rewardDescription;

    /**
     * Días de expiración del código de canje luego de completar la tarjeta.
     * NULL = sin vencimiento.
     */
    @Column(name = "expiration_days")
    private Integer expirationDays;

    @Column(nullable = false)
    @Builder.Default
    private Boolean active = true;

    @CreationTimestamp
    @Column(nullable = false, updatable = false, name = "created_at")
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(nullable = false, name = "updated_at")
    private LocalDateTime updatedAt;
}
