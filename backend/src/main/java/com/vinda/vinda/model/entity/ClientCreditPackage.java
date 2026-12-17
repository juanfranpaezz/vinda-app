package com.vinda.vinda.model.entity;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.Filter;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * Instancia de un paquete de créditos comprado por un cliente.
 *
 * Reglas de negocio:
 * - Un cliente solo puede tener 1 paquete activo por tipo (CreditPackage) por empresa
 * - Los créditos vencidos se pierden, sin extensión
 * - Auto-renovación es un flag; sin pasarela funciona como recordatorio
 */
@Entity
@Table(name = "client_credit_packages",
       indexes = {
           @Index(name = "idx_ccp_client", columnList = "client_id"),
           @Index(name = "idx_ccp_company", columnList = "company_id"),
           @Index(name = "idx_ccp_package", columnList = "credit_package_id"),
           @Index(name = "idx_ccp_active", columnList = "is_active"),
           @Index(name = "idx_ccp_expiration", columnList = "expiration_date")
       })
@Filter(name = "tenantFilter", condition = "company_id = :companyId")
@Getter @Setter
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
@ToString(exclude = {"client", "company", "creditPackage"})
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ClientCreditPackage {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @EqualsAndHashCode.Include
    private Long id;

    @Version
    private Long version;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "client_id", nullable = false)
    private UserAccount client;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "company_id", nullable = false)
    private Company company;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "credit_package_id", nullable = false)
    private CreditPackage creditPackage;

    @Column(name = "total_credits", nullable = false)
    private Integer totalCredits;

    @Column(name = "used_credits", nullable = false)
    @Builder.Default
    private Integer usedCredits = 0;

    @Column(name = "purchase_date", nullable = false)
    private LocalDate purchaseDate;

    @Column(name = "expiration_date", nullable = false)
    private LocalDate expirationDate;

    @Column(name = "is_paid", nullable = false)
    @Builder.Default
    private Boolean isPaid = false;

    @Column(name = "is_active", nullable = false)
    @Builder.Default
    private Boolean isActive = true;

    @Column(name = "auto_renew", nullable = false)
    @Builder.Default
    private Boolean autoRenew = false;

    @CreationTimestamp
    @Column(nullable = false, updatable = false, name = "created_at")
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(nullable = false, name = "updated_at")
    private LocalDateTime updatedAt;

    public int getRemainingCredits() {
        return Math.max(0, totalCredits - usedCredits);
    }

    public boolean hasEnoughCredits(int required) {
        return getRemainingCredits() >= required;
    }

    public boolean isExpired() {
        return expirationDate != null && LocalDate.now().isAfter(expirationDate);
    }

    public boolean isUsable() {
        return Boolean.TRUE.equals(isActive)
                && Boolean.TRUE.equals(isPaid)
                && !isExpired()
                && getRemainingCredits() > 0;
    }

    /**
     * Consume créditos. Devuelve true si se pudieron consumir.
     */
    public boolean useCredits(int amount) {
        if (!hasEnoughCredits(amount)) return false;
        this.usedCredits += amount;
        return true;
    }

    /**
     * Devuelve créditos (refund).
     */
    public void refundCredits(int amount) {
        this.usedCredits = Math.max(0, this.usedCredits - amount);
    }
}
