package com.vinda.vinda.model.entity;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.Filter;
import org.hibernate.annotations.UpdateTimestamp;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * Plantilla de paquete de créditos creada por el owner.
 *
 * Define: nombre, cantidad de créditos, precio, vigencia en días.
 * Los servicios cubiertos y su costo en créditos se definen en CreditPackageService (M:N).
 */
@Entity
@Table(name = "credit_packages",
       uniqueConstraints = {
           @UniqueConstraint(name = "uk_credit_package_company_name", columnNames = {"company_id", "name"})
       },
       indexes = {
           @Index(name = "idx_credit_package_company", columnList = "company_id"),
           @Index(name = "idx_credit_package_active", columnList = "is_active")
       })
@Filter(name = "tenantFilter", condition = "company_id = :companyId")
@Getter
@Setter
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
@ToString(exclude = {"company", "coveredServices"})
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class CreditPackage {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @EqualsAndHashCode.Include
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "company_id", nullable = false)
    private Company company;

    @Column(nullable = false, length = 100)
    private String name;

    @Column(columnDefinition = "TEXT")
    private String description;

    @Column(name = "total_credits", nullable = false)
    private Integer totalCredits;

    @Column(nullable = false, precision = 10, scale = 2)
    private BigDecimal price;

    @Column(length = 3, nullable = false)
    @Builder.Default
    private String currency = "ARS";

    /** Días de vigencia desde la fecha de compra. */
    @Column(name = "validity_days", nullable = false)
    private Integer validityDays;

    @Column(name = "is_active", nullable = false)
    @Builder.Default
    private Boolean isActive = true;

    @OneToMany(mappedBy = "creditPackage", cascade = CascadeType.ALL, orphanRemoval = true)
    @Builder.Default
    private List<CreditPackageService> coveredServices = new ArrayList<>();

    @CreationTimestamp
    @Column(nullable = false, updatable = false, name = "created_at")
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(nullable = false, name = "updated_at")
    private LocalDateTime updatedAt;

    @PrePersist
    @PreUpdate
    private void validate() {
        if (totalCredits != null && totalCredits <= 0) {
            throw new IllegalArgumentException("totalCredits must be > 0");
        }
        if (price != null && price.compareTo(BigDecimal.ZERO) < 0) {
            throw new IllegalArgumentException("price must be >= 0");
        }
        if (validityDays != null && validityDays <= 0) {
            throw new IllegalArgumentException("validityDays must be > 0");
        }
    }
}
