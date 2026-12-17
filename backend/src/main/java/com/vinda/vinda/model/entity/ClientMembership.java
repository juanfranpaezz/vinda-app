package com.vinda.vinda.model.entity;

import com.vinda.vinda.model.enums.MembershipStatus;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.Filter;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * Membresía activa de un cliente en una empresa.
 *
 * Ciclo de vida:
 * 1. Owner activa la membresía para un cliente → status=ACTIVE, se genera qrCode (UUID estático).
 * 2. Cliente muestra el QR desde la app.
 * 3. Owner escanea el QR en el dashboard → verifica validez.
 * 4. Si expira → status=EXPIRED. Si el owner suspende → status=SUSPENDED.
 */
@Entity
@Table(name = "client_memberships",
       indexes = {
           @Index(name = "idx_client_membership_company", columnList = "company_id"),
           @Index(name = "idx_client_membership_client", columnList = "client_id"),
           @Index(name = "idx_client_membership_plan", columnList = "plan_id"),
           @Index(name = "idx_client_membership_status", columnList = "status"),
           @Index(name = "idx_client_membership_qr", columnList = "qr_code", unique = true)
       })
@Filter(name = "tenantFilter", condition = "company_id = :companyId")
@Getter @Setter
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
@ToString(exclude = {"company", "client", "plan"})
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ClientMembership {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @EqualsAndHashCode.Include
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "company_id", nullable = false)
    private Company company;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "client_id", nullable = false)
    private UserAccount client;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "plan_id", nullable = false)
    private MembershipPlan plan;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    @Builder.Default
    private MembershipStatus status = MembershipStatus.ACTIVE;

    @Column(name = "start_date", nullable = false)
    private LocalDate startDate;

    @Column(name = "end_date", nullable = false)
    private LocalDate endDate;

    /**
     * Token estático único para el QR code.
     * Se genera una sola vez al activar la membresía.
     * Formato: UUID sin guiones (32 chars hex).
     * Es opaco — el servidor resuelve a qué membresía corresponde.
     */
    @Column(name = "qr_code", nullable = false, unique = true, length = 64)
    private String qrCode;

    @Column(name = "notes", length = 500)
    private String notes;

    @CreationTimestamp
    @Column(nullable = false, updatable = false, name = "created_at")
    private LocalDateTime createdAt;
}
