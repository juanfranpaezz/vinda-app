package com.vinda.vinda.model.entity;

import jakarta.persistence.*;
import lombok.*;

/**
 * Relación M:N entre un paquete de créditos y un servicio,
 * con el costo en créditos que tiene ese servicio dentro del paquete.
 *
 * Permite que un mismo paquete cubra distintos servicios con costos diferentes
 * (ej: Yoga 60min = 1 crédito, Taller 120min = 2 créditos).
 */
@Entity
@Table(name = "credit_package_services",
       uniqueConstraints = {
           @UniqueConstraint(name = "uk_credit_pkg_service", columnNames = {"credit_package_id", "service_id"})
       },
       indexes = {
           @Index(name = "idx_cps_package", columnList = "credit_package_id"),
           @Index(name = "idx_cps_service", columnList = "service_id")
       })
@Getter
@Setter
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
@ToString(exclude = {"creditPackage", "service"})
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class CreditPackageService {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @EqualsAndHashCode.Include
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "credit_package_id", nullable = false)
    private CreditPackage creditPackage;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "service_id", nullable = false)
    private Service service;

    /** Créditos que cuesta este servicio dentro del paquete. */
    @Column(name = "credit_cost", nullable = false)
    private Integer creditCost;

    @PrePersist
    @PreUpdate
    private void validate() {
        if (creditCost != null && creditCost <= 0) {
            throw new IllegalArgumentException("creditCost must be > 0");
        }
    }
}
