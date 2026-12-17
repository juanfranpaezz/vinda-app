package com.vinda.vinda.model.entity;

import com.vinda.vinda.model.enums.CreditTransactionType;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import java.time.LocalDateTime;

/**
 * Registro de cada movimiento de créditos (auditoría).
 *
 * Tipos:
 * - PURCHASE: compra del paquete (totalCredits de golpe)
 * - USAGE: consumo al reservar un turno
 * - REFUND: devolución por cancelación en plazo o por cancelación del owner/profesional
 * - EXPIRY: expiración automática de créditos no usados
 */
@Entity
@Table(name = "credit_transactions",
       indexes = {
           @Index(name = "idx_ct_client_package", columnList = "client_credit_package_id"),
           @Index(name = "idx_ct_appointment", columnList = "appointment_id"),
           @Index(name = "idx_ct_type", columnList = "type"),
           @Index(name = "idx_ct_created", columnList = "created_at")
       })
@Getter @Setter
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
@ToString(exclude = {"clientCreditPackage", "appointment"})
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class CreditTransaction {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @EqualsAndHashCode.Include
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "client_credit_package_id", nullable = false)
    private ClientCreditPackage clientCreditPackage;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private CreditTransactionType type;

    /** Cantidad de créditos del movimiento (siempre positivo). */
    @Column(name = "credits_amount", nullable = false)
    private Integer creditsAmount;

    /** Saldo restante después de este movimiento. */
    @Column(name = "balance_after", nullable = false)
    private Integer balanceAfter;

    /** Turno asociado al movimiento (null para PURCHASE y EXPIRY). */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "appointment_id")
    private Appointment appointment;

    @Column(length = 255)
    private String description;

    @CreationTimestamp
    @Column(nullable = false, updatable = false, name = "created_at")
    private LocalDateTime createdAt;
}
