package com.vinda.vinda.model.entity;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.Filter;

import java.time.LocalDateTime;

/**
 * Bloqueo de un cliente en una empresa (S-03).
 * Impide: nuevas reservas, mensajes en chat (excepto 1 solicitud de desbloqueo con comentario).
 */
@Entity
@Table(name = "client_blocks", indexes = {
    @Index(name = "idx_client_block_client_company", columnList = "client_id, company_id"),
    @Index(name = "idx_client_block_company_active", columnList = "company_id, is_active")
})
@Filter(name = "tenantFilter", condition = "company_id = :companyId")
@Getter @Setter
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
@ToString(exclude = {"client", "company", "blockedByUser"})
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ClientBlock {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @EqualsAndHashCode.Include
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "client_id", nullable = false)
    private ClientProfile client;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "company_id", nullable = false)
    private Company company;

    @Column(nullable = false, length = 20)
    @Enumerated(EnumType.STRING)
    private BlockReason reason;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "blocked_by_user_id", nullable = false)
    private UserAccount blockedByUser;

    @Column(nullable = false)
    @Builder.Default
    private Boolean isActive = true;

    @CreationTimestamp
    @Column(nullable = false, updatable = false, name = "blocked_at")
    private LocalDateTime blockedAt;

    @Column(name = "unblock_requested_at")
    private LocalDateTime unblockRequestedAt;

    @Column(name = "unblock_message", columnDefinition = "TEXT")
    private String unblockMessage;

    public enum BlockReason {
        MANUAL,
        STRIKES
    }
}
