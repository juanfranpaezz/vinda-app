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

import java.time.LocalDateTime;

/**
 * Tarjeta de sellos de un cliente en una empresa específica.
 *
 * Ciclo de vida:
 * 1. Se crea automáticamente cuando el primer turno COMPLETED dispara el primer sello.
 * 2. Acumula sellos (currentStamps) hasta alcanzar requiredStamps del programa.
 * 3. Al completarse: completed=true, se genera redemptionCode de 6 chars, se calcula expiresAt.
 * 4. El owner canjea la tarjeta: redeemed=true, redeemedAt=now.
 * 5. Tras completar, se crea automáticamente una nueva tarjeta en blanco.
 */
@Entity
@Table(name = "loyalty_cards",
       indexes = {
           @Index(name = "idx_loyalty_card_company", columnList = "company_id"),
           @Index(name = "idx_loyalty_card_client", columnList = "client_id"),
           @Index(name = "idx_loyalty_card_program", columnList = "loyalty_program_id"),
           @Index(name = "idx_loyalty_card_completed", columnList = "completed"),
           @Index(name = "idx_loyalty_card_redemption_code", columnList = "redemption_code")
       })
@Filter(name = "tenantFilter", condition = "company_id = :companyId")
@Getter
@Setter
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
@ToString(exclude = {"company", "client", "loyaltyProgram"})
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class LoyaltyCard {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @EqualsAndHashCode.Include
    private Long id;

    /**
     * Optimistic locking version (B6 F-07 2026-04-25).
     * Defense-in-depth complementing native atomic UPDATE in repository for currentStamps++.
     * Catches concurrent stamp grants (e.g. owner mobile button + auto-trigger on completeAppointment).
     */
    @Version
    @Column(name = "version", nullable = false)
    @Builder.Default
    private Long version = 0L;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "company_id", nullable = false)
    private Company company;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "client_id", nullable = false)
    private UserAccount client;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "loyalty_program_id", nullable = false)
    private LoyaltyProgram loyaltyProgram;

    @Column(name = "current_stamps", nullable = false)
    @Builder.Default
    private Integer currentStamps = 0;

    @Column(nullable = false)
    @Builder.Default
    private Boolean completed = false;

    @Column(name = "completed_at")
    private LocalDateTime completedAt;

    /** Código alfanumérico de 6 caracteres generado al completar la tarjeta. */
    @Column(name = "redemption_code", length = 6)
    private String redemptionCode;

    @Column(nullable = false)
    @Builder.Default
    private Boolean redeemed = false;

    @Column(name = "redeemed_at")
    private LocalDateTime redeemedAt;

    /** Fecha de expiración del código de canje. NULL si el programa no tiene vencimiento. */
    @Column(name = "expires_at")
    private LocalDateTime expiresAt;

    @CreationTimestamp
    @Column(nullable = false, updatable = false, name = "created_at")
    private LocalDateTime createdAt;
}
