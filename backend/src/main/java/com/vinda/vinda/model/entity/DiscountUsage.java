package com.vinda.vinda.model.entity;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import java.time.LocalDateTime;

/**
 * Tracks which Company (owner) redeemed a DiscountCode and when.
 *
 * Unique constraint (discount_code_id, company_id) enforces the 1-use-per-owner
 * policy at the DB level in addition to the service-level check.
 *
 * Intentionally NOT tenant-scoped — this is platform billing data, not company data.
 * R-04 does NOT apply.
 */
@Entity
@Table(name = "discount_usages",
       uniqueConstraints = {
           @UniqueConstraint(
               name = "uq_discount_usage_code_company",
               columnNames = {"discount_code_id", "company_id"}
           )
       },
       indexes = {
           @Index(name = "idx_discount_usage_code", columnList = "discount_code_id"),
           @Index(name = "idx_discount_usage_company", columnList = "company_id")
       })
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
public class DiscountUsage {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @EqualsAndHashCode.Include
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "discount_code_id", nullable = false)
    private DiscountCode discountCode;

    /**
     * The owner company that used this code. Identifies the tenant-owner, not the tenant itself.
     * This FK is to Company (the billing unit), which is the correct entity for SaaS subscription.
     */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "company_id", nullable = false)
    private Company company;

    /**
     * ARS amount actually discounted at redemption time. Useful for accounting / audit.
     * Captured so historical records remain accurate even if the code's amount changes.
     */
    @Column(name = "discount_applied_amount", nullable = false, precision = 10, scale = 2)
    private java.math.BigDecimal discountAppliedAmount;

    /**
     * Plan price before discount — for audit trail.
     */
    @Column(name = "original_amount", nullable = false, precision = 10, scale = 2)
    private java.math.BigDecimal originalAmount;

    /**
     * Final plan price after discount — what was sent to MP.
     */
    @Column(name = "final_amount", nullable = false, precision = 10, scale = 2)
    private java.math.BigDecimal finalAmount;

    @CreationTimestamp
    @Column(name = "used_at", nullable = false, updatable = false)
    private LocalDateTime usedAt;
}
