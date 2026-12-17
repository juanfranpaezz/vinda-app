package com.vinda.vinda.model.entity;

import com.vinda.vinda.model.enums.DiscountType;
import jakarta.persistence.*;
import jakarta.validation.constraints.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * Platform-wide discount code created by VINDA admin.
 *
 * NOT tenant-scoped (no companyId) — codes are shared across all tenants.
 * R-04 does NOT apply here: this is a platform resource, not company data.
 *
 * One usage per (owner, code) pair enforced by DiscountUsage FK constraint.
 * See DiscountCodeService.validateAndApply() for full validation chain.
 */
@Entity
@Table(name = "discount_codes",
       uniqueConstraints = {
           @UniqueConstraint(name = "uq_discount_code", columnNames = "code")
       },
       indexes = {
           @Index(name = "idx_discount_code_code", columnList = "code"),
           @Index(name = "idx_discount_code_active", columnList = "active"),
           @Index(name = "idx_discount_code_valid_until", columnList = "valid_until")
       })
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
public class DiscountCode {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @EqualsAndHashCode.Include
    private Long id;

    /**
     * Human-readable code, e.g. "EARLY2026", "BETA50", "WELLNESSFEST25".
     * Stored upper-case. Unique across the platform.
     */
    @NotNull
    @Size(min = 3, max = 50)
    @Column(nullable = false, unique = true, length = 50)
    private String code;

    /**
     * PERCENT or FIXED. Determines how {@code amount} is interpreted at apply-time.
     */
    @NotNull
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private DiscountType type;

    /**
     * For PERCENT: value in [1, 100]. For FIXED: ARS amount > 0.
     * Validation at creation time: PERCENT > 100 is rejected.
     */
    @NotNull
    @DecimalMin(value = "0.01", message = "El monto del descuento debe ser mayor a 0.")
    @Column(nullable = false, precision = 10, scale = 2)
    private BigDecimal amount;

    /**
     * Inclusive start date. Null = no lower bound (valid from creation).
     */
    @Column(name = "valid_from")
    private LocalDate validFrom;

    /**
     * Inclusive end date. Null = no expiry.
     */
    @Column(name = "valid_until")
    private LocalDate validUntil;

    /**
     * Maximum number of distinct owners that can redeem this code.
     * Null = unlimited.
     */
    @Column(name = "max_uses")
    private Integer maxUses;

    /**
     * Number of distinct owners that have successfully used this code.
     * Incremented atomically in DiscountCodeService inside the billing transaction.
     */
    @Column(name = "current_uses", nullable = false)
    @Builder.Default
    private int currentUses = 0;

    /**
     * Soft-delete / deactivate flag. Admin can toggle without deleting.
     */
    @Column(nullable = false)
    @Builder.Default
    private boolean active = true;

    /**
     * Admin user who created this code. Set at creation, never changed.
     */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "created_by", nullable = false)
    private UserAccount createdBy;

    /**
     * Optional plan restriction for this code.
     *
     * P2 (CEO 2026-04-24): Admin can restrict a code to one or more specific plans.
     * Stored as a comma-separated list of SubscriptionPlan names, e.g. "ESENCIAL,ASISTENTE".
     * Null or blank string = no restriction (code applies to ALL plans).
     *
     * Service-level check in doValidate(): if this field is non-blank, the owner's current
     * subscriptionPlan must appear in the list — otherwise the code is rejected.
     * See DiscountCodeServiceImpl.doValidate() for the exact check.
     */
    @Column(name = "applicable_plans", length = 200)
    private String applicablePlans;

    /**
     * Optional free-form description, e.g. "Early adopter Q2 2026" or "Wellness Fest promo".
     */
    @Column(length = 255)
    private String description;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;
}
